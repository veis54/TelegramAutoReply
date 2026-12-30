package com.example.autoreply
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.widget.*
import android.graphics.Color

class MainActivity : Activity() {
    private lateinit var store:Store
    private lateinit var layout:LinearLayout
    private lateinit var status:TextView
    private lateinit var authPanel:LinearLayout
    private lateinit var rulesPanel:LinearLayout
    private var lastAuth=""
    private val handler=Handler(Looper.getMainLooper())
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun label(text:String,size:Float=16f)=TextView(this).apply { this.text=text; textSize=size; setPadding(0,dp(8),0,dp(8)) }
    private fun button(parent:LinearLayout,title:String,action:()->Unit) {
        parent.addView(Button(this).apply { text=title; isAllCaps=false; setOnClickListener { action() } })
    }
    private fun field(parent:LinearLayout,hint:String,kind:Int=InputType.TYPE_CLASS_TEXT):EditText =
        EditText(this).apply { this.hint=hint; inputType=kind; parent.addView(this) }
    private fun toast(msg:String)=Toast.makeText(this,msg,Toast.LENGTH_LONG).show()
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,android.view.WindowManager.LayoutParams.FLAG_SECURE)
        store=Store(this)
        layout=column().apply { setPadding(dp(20),dp(20),dp(20),dp(24)); setBackgroundColor(Color.rgb(17,19,26)) }
        val scroll=ScrollView(this).apply { addView(layout); clipToPadding=false }
        if(android.os.Build.VERSION.SDK_INT>=35) scroll.setOnApplyWindowInsetsListener { v,insets ->
            val bars=insets.getInsets(android.view.WindowInsets.Type.systemBars())
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom); insets
        }
        layout.addView(label("Telegram AutoReply",28f))
        status=label("Нет подключения"); layout.addView(status)
        button(layout,"Подключить Telegram / запустить службу") {
            if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),10)
            startForegroundService(Intent(this,MonitorService::class.java))
        }
        authPanel=column(); layout.addView(authPanel)
        val toggle=Switch(this).apply {
            text="Автоматически отправлять ответы"
            isChecked=store.enabled
            setOnCheckedChangeListener { _,checked ->
                store.enabled=checked
                if(checked) startForegroundService(Intent(this@MainActivity,MonitorService::class.java))
            }
        }
        layout.addView(toggle)
        button(layout,"Остановить службу и автоответы") {
            toggle.isChecked=false; store.enabled=false; Telegram.pause(); stopService(Intent(this,MonitorService::class.java))
        }
        button(layout,"Настройки батареи") {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }.onFailure { toast("Откройте настройки батареи вручную") }
        }
        layout.addView(label("Правила",22f))
        rulesPanel=column(); layout.addView(rulesPanel); renderRules()
        button(layout,"Добавить правило") {
            if(Telegram.auth!="authorizationStateReady") toast("Сначала подключите Telegram") else chooseGroup()
        }
        button(layout,"История отправки") {
            AlertDialog.Builder(this).setTitle("Последние 50 событий").setMessage((listOf(Telegram.diagnostic)+store.history()).joinToString("\n").ifBlank { "Пока нет отправок" }).setPositiveButton("Закрыть",null).show()
        }
        setContentView(scroll)
    }
    private val tick=object:Runnable {
        override fun run() {
            status.text=when(Telegram.auth) {
                "authorizationStateReady" -> "Аккаунт подключён • "+(if(!Telegram.running) "служба остановлена" else if(Telegram.connection=="connectionStateReady") "сеть подключена" else "подключение к сети")
                "authorizationStateWaitTdlibParameters" -> "Нужны API ID и API Hash"
                "authorizationStateWaitPhoneNumber" -> "Введите номер телефона"
                "authorizationStateWaitCode" -> "Введите код Telegram"
                "authorizationStateWaitPassword" -> "Требуется пароль 2FA"
                "authorizationStateWaitEmailAddress" -> "Введите электронную почту"
                "authorizationStateWaitEmailCode" -> "Введите код из письма"
                "Не подключено" -> "Не подключено"
                else -> "Состояние: "+Telegram.auth
            } + if(Telegram.error.isNotBlank()) "\n"+Telegram.error else ""
            if(lastAuth!=Telegram.auth) { lastAuth=Telegram.auth; renderAuth() }
            handler.postDelayed(this,700)
        }
    }
    override fun onResume() { super.onResume(); handler.post(tick) }
    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }
    private fun renderAuth() {
        authPanel.removeAllViews()
        when(lastAuth) {
            "authorizationStateWaitTdlibParameters" -> {
                authPanel.addView(label("Получите API ID и Hash на my.telegram.org → API development tools. Введите только здесь."))
                val id=field(authPanel,"API ID",InputType.TYPE_CLASS_NUMBER)
                val hash=field(authPanel,"API Hash",InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
                button(authPanel,"Сохранить и продолжить") {
                    val n=id.text.toString().toIntOrNull(); val s=hash.text.toString().trim()
                    if(n==null || n<=0 || !s.matches(Regex("[a-fA-F0-9]{32}"))) toast("Проверьте API ID и Hash")
                    else if(Telegram.credentials(n,s)) { hash.text.clear(); toast("Подключаемся…") }
                }
            }
            "authorizationStateWaitPhoneNumber","authorizationStateWaitCode","authorizationStateWaitPassword","authorizationStateWaitEmailAddress","authorizationStateWaitEmailCode" -> {
                val kind=when(lastAuth) {
                    "authorizationStateWaitPhoneNumber" -> InputType.TYPE_CLASS_PHONE
                    "authorizationStateWaitPassword" -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    "authorizationStateWaitEmailAddress" -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                    else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                val input=field(authPanel,when(lastAuth) {
                    "authorizationStateWaitPhoneNumber" -> "+7…"
                    "authorizationStateWaitPassword" -> "Пароль 2FA"
                    "authorizationStateWaitEmailAddress" -> "Электронная почта"
                    else -> "Код подтверждения"
                },kind)
                button(authPanel,"Продолжить") {
                    val s=input.text.toString()
                    if(s.isNotBlank()) { Telegram.login(if(lastAuth=="authorizationStateWaitPassword") s else s.trim()); input.text.clear() }
                }
            }
            "authorizationStateReady" -> authPanel.addView(label("Подключён личный аккаунт. Выберите группу и авторов."))
            "Не подключено" -> {}
            else -> authPanel.addView(label("Особый способ входа или регистрация нового аккаунта пока не поддерживаются."))
        }
    }
    private fun renderRules() {
        rulesPanel.removeAllViews()
        val rules=store.rules()
        if(rules.isEmpty()) rulesPanel.addView(label("Нет правил."))
        rules.forEachIndexed { index,r ->
            rulesPanel.addView(label(r.chatName+"\n"+r.userNames+"\nНачало: "+r.prefix+"\nОтвет: "+r.template))
            if(!r.prefix.equals(MessageMatcher.KGT,true)) button(rulesPanel,"Сменить триггер на «На КГТ необходимо»") {
                if(store.saveRules(rules.mapIndexed { i,v -> if(i==index) v.copy(prefix=MessageMatcher.KGT) else v })) renderRules()
                else toast("Не удалось сохранить правило")
            }
            button(rulesPanel,"Удалить правило "+(index+1)) {
                AlertDialog.Builder(this).setMessage("Удалить это правило?").setNegativeButton("Отмена",null).setPositiveButton("Удалить") { _,_ ->
                    store.saveRules(store.rules().filterIndexed { i,_ -> i!=index }); renderRules()
                }.show()
            }
        }
    }
    private fun chooseGroup() {
        Telegram.refresh()
        val groups=Telegram.chats()
        AlertDialog.Builder(this).setTitle("Группа Telegram")
            .setItems(groups.map { it.name }.toTypedArray()) { _,i -> chooseUsers(groups[i]) }
            .setNeutralButton("Поиск по @username") { _,_ ->
                val input=EditText(this).apply { hint="@group" }
                AlertDialog.Builder(this).setTitle("Публичная группа").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Найти") { _,_ ->
                    Telegram.findGroup(input.text.toString()) { choice -> runOnUiThread { if(choice==null) toast("Группа не найдена") else chooseUsers(choice) } }
                }.show()
            }.setNegativeButton("Закрыть",null).setPositiveButton("Обновить список") { _,_ -> handler.postDelayed({ chooseGroup() },1000) }.show()
    }
    private fun chooseUsers(group:Telegram.Choice,selected:LinkedHashMap<Long,String> = linkedMapOf()) {
        val box=column().apply { setPadding(dp(20),0,dp(20),0) }
        box.addView(label("Выбрано: "+selected.values.joinToString(", ").ifBlank { "никого" }))
        val query=field(box,"Имя или username участника")
        AlertDialog.Builder(this).setTitle(group.name).setView(box)
            .setNegativeButton("Отмена",null)
            .setNeutralButton("Найти участников") { _,_ ->
                Telegram.members(group.id,query.text.toString().trim()) { members -> runOnUiThread {
                    if(members.isEmpty()) { toast("Нет доступных участников. Введите имя точнее."); chooseUsers(group,selected); return@runOnUiThread }
                    val checked=members.map { selected.containsKey(it.id) }.toBooleanArray()
                    AlertDialog.Builder(this).setTitle("Выберите авторов")
                        .setMultiChoiceItems(members.map { it.name+" • "+it.id }.toTypedArray(),checked) { _,i,on -> checked[i]=on }
                        .setNegativeButton("Отмена") { _,_ -> chooseUsers(group,selected) }
                        .setPositiveButton("Готово") { _,_ ->
                            members.forEachIndexed { i,m -> if(checked[i]) selected[m.id]=m.name else selected.remove(m.id) }
                            chooseUsers(group,selected)
                        }.show()
                } }
            }.setPositiveButton("Далее") { _,_ -> if(selected.isEmpty()) { toast("Выберите хотя бы одного человека"); chooseUsers(group,selected) } else ruleEditor(group,selected) }.show()
    }
    private fun ruleEditor(group:Telegram.Choice,selected:Map<Long,String>) {
        val box=column().apply { setPadding(dp(20),0,dp(20),0) }
        val prefix=field(box,"Начало сообщения").apply { setText(MessageMatcher.KGT) }
        val reply=field(box,"Ответ с {date}",InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        box.addView(label("«На КГТ необходимо» ищется в любом месте текста. Другие фразы — с начала. Вместо {date} подставится первая дата. Без даты ответ не отправляется."))
        val dialog=AlertDialog.Builder(this).setTitle("Новое правило").setView(box).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val p=prefix.text.toString().trim(); val r=MessageMatcher.renderReply(reply.text.toString().trim(),"{date}")
                if(p.isBlank()) { prefix.error="Введите триггер"; return@setOnClickListener }
                if(!r.contains("{date}") || r.length>3900) { reply.error="Укажите {date} в ответе до 3900 символов"; return@setOnClickListener }
                if(store.saveRules(store.rules()+Rule(group.id,group.name,selected.keys.toSet(),selected.values.joinToString(", "),p,r))) { renderRules(); dialog.dismiss() }
                else toast("Не удалось сохранить правило")
            }
        }
        dialog.show()
    }
}

