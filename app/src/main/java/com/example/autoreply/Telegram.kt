package com.example.autoreply

import android.content.Context
import android.os.Build
import org.drinkless.tdlib.JsonClient
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

object Telegram {
    data class Choice(val id:Long,val name:String)
    @Volatile var auth = "Не подключено"; private set
    @Volatile var connection = ""; private set
    @Volatile var error = ""; private set
    @Volatile var running = false; private set
    @Volatile private var client = 0
    private lateinit var context: Context
    private lateinit var store: Store
    private val callbacks = ConcurrentHashMap<Long,(JSONObject)->Unit>()
    private val seq = AtomicLong()
    private val groups = ConcurrentHashMap<Long,String>()
    private val users = ConcurrentHashMap<Long,String>()
    private val pending = ConcurrentHashMap<Pair<Long,Long>,Long>()
    @Volatile var diagnostic = "Ожидание сообщения в выбранной группе"; private set
    private var startedAt = 0L
    fun json(type:String,vararg fields:Pair<String,Any?>):JSONObject = JSONObject().put("@type",type).apply {
        fields.forEach { (k,v) -> put(k,v ?: JSONObject.NULL) }
    }
    private fun JSONObject.type() = optString("@type")
    fun chats(): List<Choice> = groups.map { Choice(it.key,it.value) }.sortedBy { it.name.lowercase() }
    @Synchronized fun start(ctx: Context) {
        running = true
        if(client != 0) return
        context = ctx.applicationContext
        store = Store(context)
        startedAt = System.currentTimeMillis()/1000
        try {
            JsonClient.execute(json("setLogVerbosityLevel","new_verbosity_level" to 0).toString())
            client = JsonClient.createClientId()
            Thread({
                while(true) {
                    try {
                        val raw = JsonClient.receive(1.0) ?: continue
                        val j = JSONObject(raw)
                        if(j.optInt("@client_id",client) != client) continue
                        if(j.has("@extra")) callbacks.remove(j.optLong("@extra"))?.invoke(j)
                        else update(j)
                    } catch(_: Exception) { error = "Ошибка обработки данных Telegram" }
                }
            },"TDLib receiver").apply { isDaemon=true; start() }
            request(json("getOption","name" to "version"))
        } catch(_: Throwable) { running=false; auth="Библиотека TDLib недоступна"; error="Проверьте сборку APK" }
    }
    fun pause() { running=false }
    private fun request(j:JSONObject, cb:((JSONObject)->Unit)? = null) {
        if(client==0) return
        if(cb!=null) {
            val id=seq.incrementAndGet()
            j.put("@extra",id); callbacks[id]=cb
        }
        JsonClient.send(client,j.toString())
    }
    private fun authRequest(j:JSONObject) {
        error=""
        request(j) { if(it.type()=="error") error="Telegram отклонил запрос (код "+it.optInt("code")+"). Проверьте ввод и повторите." }
    }
    fun credentials(id:Int,hash:String):Boolean {
        if(auth!="authorizationStateWaitTdlibParameters") return false
        return runCatching { check(store.setCredentials(id,hash)); parameters(); true }.getOrElse { error="Не удалось безопасно сохранить данные"; false }
    }
    private fun parameters() {
        try {
            val (id,hash)=store.credentials() ?: return
            authRequest(json("setTdlibParameters",
                "database_directory" to java.io.File(context.filesDir,"td-db").absolutePath,
                "files_directory" to java.io.File(context.filesDir,"td-files").absolutePath,
                "database_encryption_key" to store.databaseKey(),
                "use_file_database" to true,"use_chat_info_database" to true,"use_message_database" to true,
                "use_secret_chats" to false,"use_test_dc" to false,"api_id" to id,"api_hash" to hash,
                "system_language_code" to "ru","device_model" to Build.MODEL,"system_version" to Build.VERSION.RELEASE,"application_version" to "0.3.0"))
        } catch(_:Exception) { error="Не удалось открыть защищённые данные" }
    }
    fun login(input:String) {
        when(auth) {
            "authorizationStateWaitPhoneNumber" -> authRequest(json("setAuthenticationPhoneNumber","phone_number" to input))
            "authorizationStateWaitCode" -> authRequest(json("checkAuthenticationCode","code" to input))
            "authorizationStateWaitPassword" -> authRequest(json("checkAuthenticationPassword","password" to input))
            "authorizationStateWaitEmailAddress" -> authRequest(json("setAuthenticationEmailAddress","email_address" to input))
            "authorizationStateWaitEmailCode" -> authRequest(json("checkAuthenticationEmailCode","code" to json("emailAddressAuthenticationCode","code" to input)))
        }
    }
    fun refresh() {
        if(auth!="authorizationStateReady") return
        val list=json("chatListMain")
        request(json("loadChats","chat_list" to list,"limit" to 100)) {
            if(it.type()!="error") refresh()
        }
        request(json("getChats","chat_list" to list,"limit" to 1000)) { r ->
            val ids=r.optJSONArray("chat_ids") ?: return@request
            for(i in 0 until ids.length()) request(json("getChat","chat_id" to ids.getLong(i))) { cacheChat(it) }
        }
    }
    fun findGroup(username:String, cb:(Choice?)->Unit) {
        request(json("searchPublicChat","username" to username.trim().removePrefix("@"))) { r ->
            cacheChat(r); val id=r.optLong("id")
            cb(groups[id]?.let { Choice(id,it) })
        }
    }
    fun members(chat:Long,query:String,cb:(List<Choice>)->Unit) {
        request(json("searchChatMembers","chat_id" to chat,"query" to query,"limit" to 50)) { r ->
            val a=r.optJSONArray("members")
            if(a==null || a.length()==0) { cb(emptyList()); return@request }
            val ids=(0 until a.length()).mapNotNull { i ->
                a.optJSONObject(i)?.optJSONObject("member_id")?.takeIf { it.type()=="messageSenderUser" }?.optLong("user_id")
            }.distinct()
            if(ids.isEmpty()) { cb(emptyList()); return@request }
            val result=mutableListOf<Choice>()
            var left=ids.size
            ids.forEach { id ->
                request(json("getUser","user_id" to id)) { u ->
                    cacheUser(u)
                    result.add(Choice(id,users[id] ?: "ID $id"))
                    if(--left==0) cb(result.sortedBy { it.name.lowercase() })
                }
            }
        }
    }
    private fun cacheUser(j:JSONObject) {
        if(j.type()!="user") return
        val id=j.optLong("id")
        users[id]=(j.optString("first_name")+" "+j.optString("last_name")).trim().ifBlank { "ID $id" }
    }
    private fun cacheChat(j:JSONObject) {
        if(j.type()!="chat") return
        val type=j.optJSONObject("type") ?: return
        if(type.type()=="chatTypeBasicGroup" || (type.type()=="chatTypeSupergroup" && !type.optBoolean("is_channel")))
            groups[j.optLong("id")]=j.optString("title")
    }
    private fun update(j:JSONObject) {
        when(j.type()) {
            "updateAuthorizationState" -> {
                auth=j.getJSONObject("authorization_state").type()
                error=""
                if(auth=="authorizationStateWaitTdlibParameters") parameters()
                if(auth=="authorizationStateReady") refresh()
            }
            "updateConnectionState" -> connection=j.getJSONObject("state").type()
            "updateNewChat" -> cacheChat(j.getJSONObject("chat"))
            "updateChatTitle" -> { val id=j.optLong("chat_id"); if(groups.containsKey(id)) groups[id]=j.optString("title") }
            "updateUser" -> cacheUser(j.getJSONObject("user"))
            "updateNewMessage" -> message(j.getJSONObject("message"))
            "updateMessageSendSucceeded","updateMessageSendFailed" -> {
                val m=j.getJSONObject("message")
                val chat=m.optLong("chat_id")
                pending.remove(chat to j.optLong("old_message_id"))?.let { original ->
                    store.status(chat,original,if(j.type()=="updateMessageSendSucceeded") "Отправлено" else "Ошибка отправки")
                }
            }
        }
    }
    private fun message(m:JSONObject) {
        if(!running || auth!="authorizationStateReady" || !store.enabled || m.optBoolean("is_outgoing")) return
        // Ignore old messages loaded from history or delivered long after reconnect.
        val now=System.currentTimeMillis()/1000
        val date=m.optLong("date")
        if(date<startedAt || now-date>120 || date>now+60) return
        val sender=m.optJSONObject("sender_id") ?: return
        if(sender.type()!="messageSenderUser") return
        val chat=m.optLong("chat_id")
        val rules=store.rules().filter { it.chat==chat }
        if(rules.isEmpty()) return
        val user=sender.optLong("user_id")
        val content=m.optJSONObject("content") ?: return
        if(rules.none { user in it.users }) { diagnostic="Пропуск — другой автор"; return }
        val body=(if(content.type()=="messageText") content.optJSONObject("text") else content.optJSONObject("caption"))?.optString("text") ?: return
        val rule=rules.firstOrNull { user in it.users && MessageMatcher.matchesPrefix(body,it.prefix) }
        if(rule==null) { diagnostic="Пропуск — триггер не найден"; return }
        val found=MessageMatcher.firstDate(body)
        if(found==null) { diagnostic="Триггер найден, но нет корректной даты"; return }
        diagnostic="Триггер найден — дата $found"
        val reply=MessageMatcher.renderReply(rule.template,found)
        if(reply.isBlank() || reply.length>4096) return
        val original=m.optLong("id")
        if(!store.claim(chat,original)) return
        val query=json("sendMessage","chat_id" to chat,
            "topic_id" to m.optJSONObject("topic_id"),
            "input_message_content" to json("inputMessageText","text" to json("formattedText","text" to reply),"clear_draft" to false))
        request(query) { r ->
            if(r.type()=="error") store.status(chat,original,"Ошибка отправки ("+r.optInt("code")+")")
            else if(r.type()=="message") {
                if(r.isNull("sending_state")) store.status(chat,original,"Отправлено")
                else { pending[chat to r.optLong("id")]=original; store.status(chat,original,"В очереди Telegram") }
            }
        }
    }
}

