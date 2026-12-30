package com.euthopiar.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.euthopiar.core.sync.supabase.CloudCustomStream
import com.euthopiar.core.sync.supabase.CloudCustomAccountLink
import com.euthopiar.data.sync.supabase.SupabaseSyncManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private data class StreamItem(val id: String, val name: String, val url: String, val note: String)
private data class AccountItem(val id: String, val name: String, val links: List<String>, val note: String)

private class CustomLinksStore(context: Context, userScope: String) {
    private val prefs = context.getSharedPreferences("custom_links_v1_${userScope}", Context.MODE_PRIVATE)
    fun streams() = runCatching {
        val a = JSONArray(prefs.getString("streams", "[]"))
        (0 until a.length()).map { val o=a.getJSONObject(it); StreamItem(o.getString("id"),o.getString("name"),o.getString("url"),o.optString("note")) }
    }.getOrDefault(emptyList())
    fun accounts() = runCatching {
        val a = JSONArray(prefs.getString("accounts", "[]"))
        (0 until a.length()).map { val o=a.getJSONObject(it); val l=o.optJSONArray("links")?:JSONArray()
            AccountItem(o.getString("id"),o.getString("name"),(0 until l.length()).map { l.getString(it) },o.optString("note")) }
    }.getOrDefault(emptyList())
    fun saveStreams(items: List<StreamItem>) { prefs.edit().putString("streams", JSONArray().apply {
        items.forEach { put(JSONObject().put("id",it.id).put("name",it.name).put("url",it.url).put("note",it.note)) }
    }.toString()).apply() }
    fun saveAccounts(items: List<AccountItem>) { prefs.edit().putString("accounts", JSONArray().apply {
        items.forEach { put(JSONObject().put("id",it.id).put("name",it.name).put("links",JSONArray(it.links)).put("note",it.note)) }
    }.toString()).apply() }
    fun clearStreams() { saveStreams(emptyList()) }
    fun clearAccounts() { saveAccounts(emptyList()) }
}

/** Local-first custom URL manager. Playback is handed to the app's existing Media3 player. */
@Composable
fun CustomLinksScreen(onPlayStream: (String, String) -> Unit, modifier: Modifier = Modifier) {
    val context= LocalContext.current
    val cloud= remember(context) { SupabaseSyncManager.getInstance(context) }
    val session by cloud.sessionFlow.collectAsState()
    val cloudUserId = session?.userId
    val store= remember(context, cloudUserId) { CustomLinksStore(context, cloudUserId ?: "local") }
    val streams= remember(store) { mutableStateListOf<StreamItem>().apply { addAll(store.streams()) } }
    val accounts= remember(store) { mutableStateListOf<AccountItem>().apply { addAll(store.accounts()) } }
    val clipboard= LocalClipboardManager.current
    val scope= rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }; var url by remember { mutableStateOf("") }; var note by remember { mutableStateOf("") }
    var links by remember { mutableStateOf("") }; var message by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var editingId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cloudUserId, store) {
        if (cloudUserId != null) {
            // Import anything saved before sign-in into this cloud account. Keep each local
            // collection until its corresponding cloud upsert succeeds, so an offline login
            // never strands or discards the anonymous-device entries.
            val anonymousStore = CustomLinksStore(context, "local")
            val anonymousStreams = anonymousStore.streams()
            val anonymousAccounts = anonymousStore.accounts()
            anonymousStreams.forEach { item ->
                if (streams.none { it.id == item.id }) streams.add(item)
            }
            anonymousAccounts.forEach { item ->
                if (accounts.none { it.id == item.id }) accounts.add(item)
            }

            val remoteStreamsResult = cloud.restClient.pullCustomStreams(cloudUserId)
            val remoteAccountsResult = cloud.restClient.pullCustomAccountLinks(cloudUserId)
            remoteStreamsResult.getOrNull().orEmpty().forEach { remote ->
                val local = streams.indexOfFirst { it.id == remote.id }
                val item = StreamItem(remote.id, remote.name, remote.streamUrl, remote.notes)
                if (local >= 0) streams[local] = item else streams.add(item)
            }
            remoteAccountsResult.getOrNull().orEmpty().forEach { remote ->
                val local = accounts.indexOfFirst { it.id == remote.id }
                val item = AccountItem(remote.id, remote.serviceName, remote.links, remote.comments)
                if (local >= 0) accounts[local] = item else accounts.add(item)
            }
            store.saveStreams(streams)
            store.saveAccounts(accounts)
            val streamPush = cloud.restClient.upsertCustomStreams(streams.map {
                CloudCustomStream(it.id, cloudUserId, it.name, it.url, it.note)
            })
            val accountPush = cloud.restClient.upsertCustomAccountLinks(accounts.map {
                CloudCustomAccountLink(it.id, cloudUserId, it.name, it.links, it.note)
            })
            if (streamPush.isSuccess) anonymousStore.clearStreams()
            if (accountPush.isSuccess) anonymousStore.clearAccounts()
            message = if (streamPush.isSuccess && accountPush.isSuccess &&
                remoteStreamsResult.isSuccess && remoteAccountsResult.isSuccess) {
                "Private cloud links synced, including links saved before sign-in."
            } else {
                "Cloud sync needs attention. Unsent local links are being kept on this device."
            }
        } else {
            message = "Sign in to sync these links across your devices. Local saving still works."
        }
    }
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Custom Links", style=MaterialTheme.typography.headlineMedium)
        Text("Save your own streams, websites and account notes.", color=MaterialTheme.colorScheme.onSurfaceVariant)
        TabRow(selectedTabIndex=tab) {
            Tab(tab==0,{tab=0;editingId=null;name="";url="";links="";note=""},text={Text("M3U8 Streams")})
            Tab(tab==1,{tab=1;editingId=null;name="";url="";links="";note=""},text={Text("Accounts & Notes")})
        }
        if (message.isNotBlank()) Text(message, color=MaterialTheme.colorScheme.primary)
        if (tab==0) {
            OutlinedTextField(name,{name=it},label={Text("Stream name")},modifier=Modifier.fillMaxWidth(),singleLine=true)
            OutlinedTextField(url,{url=it},label={Text("M3U8 URL")},modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri),singleLine=true)
            OutlinedTextField(note,{note=it},label={Text("Notes (optional)")},modifier=Modifier.fillMaxWidth())
            Button(onClick={
                val u=url.trim()
                if (!validHttp(u) || !u.substringBefore('?').endsWith(".m3u8",true)) message="Enter a valid HTTP(S) .m3u8 URL."
                else {
                    val updated = StreamItem(editingId ?: UUID.randomUUID().toString(),name.trim().ifBlank{"My stream"},u,note.trim())
                    val index = streams.indexOfFirst { it.id == updated.id }
                    if (index >= 0) streams[index] = updated else streams.add(updated)
                    store.saveStreams(streams)
                    cloudUserId?.let { userId -> scope.launch {
                        val result = cloud.restClient.upsertCustomStreams(listOf(CloudCustomStream(updated.id,userId,updated.name,updated.url,updated.note)))
                        message = if(result.isSuccess) "Stream saved and synced." else "Saved locally; cloud sync failed: ${result.exceptionOrNull()?.message}"
                    } }
                    editingId=null;name="";url="";note="";message="Stream saved locally."
                }
            },modifier=Modifier.fillMaxWidth()){Text(if(editingId != null) "Save stream changes" else "Add stream",color=LocalContentColor.current)}
            if(streams.isEmpty()) Text("No custom streams saved.")
            LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                items(streams,key={it.id}) { item ->
                    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text(item.name,style=MaterialTheme.typography.titleMedium); Text(item.url,style=MaterialTheme.typography.bodySmall)
                        TextButton(onClick={editingId=item.id;name=item.name;url=item.url;note=item.note}){Text("Edit")}
                        if(item.note.isNotBlank()) Text(item.note)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button(enabled=!busy,onClick={busy=true;message="Checking playlist…";scope.launch {
                                val result=withContext(Dispatchers.IO){checkPlaylist(item.url)}
                                busy=false;message=result
                            }}){Text(if(busy)"Checking…" else "Test",color=LocalContentColor.current)}
                            Button(onClick={onPlayStream(item.name,item.url)}){Icon(Icons.Outlined.PlayArrow,null);Text("Play",color=LocalContentColor.current)}
                            IconButton(onClick={clipboard.setText(AnnotatedString(item.url));message="URL copied."}){Icon(Icons.Outlined.ContentCopy,"Copy URL")}
                            IconButton(onClick={deleteId=item.id}){Icon(Icons.Outlined.Delete,"Delete")}
                        }
                    } }
                }
            }
        } else {
            OutlinedTextField(name,{name=it},label={Text("Site / account name")},modifier=Modifier.fillMaxWidth(),singleLine=true)
            OutlinedTextField(links,{links=it},label={Text("Links (one URL per line)")},modifier=Modifier.fillMaxWidth(),minLines=2)
            OutlinedTextField(note,{note=it},label={Text("Comments / notes")},modifier=Modifier.fillMaxWidth(),minLines=2)
            Text("Do not save passwords, API keys, cookies or other secrets.",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
            Button(onClick={
                val parsed=links.lines().map{it.trim()}.filter{it.isNotBlank()}
                if(name.isBlank() || parsed.isEmpty() || parsed.any{!validHttp(it)}) message="Enter a name and valid HTTP(S) links."
                else {
                    val updated = AccountItem(editingId ?: UUID.randomUUID().toString(),name.trim(),parsed,note.trim())
                    val index = accounts.indexOfFirst { it.id == updated.id }
                    if(index >= 0) accounts[index] = updated else accounts.add(updated)
                    store.saveAccounts(accounts)
                    cloudUserId?.let { userId -> scope.launch {
                        val result = cloud.restClient.upsertCustomAccountLinks(listOf(CloudCustomAccountLink(updated.id,userId,updated.name,updated.links,updated.note)))
                        message = if(result.isSuccess) "Links saved and synced." else "Saved locally; cloud sync failed: ${result.exceptionOrNull()?.message}"
                    } }
                    editingId=null;name="";links="";note="";message="Links saved locally."
                }
            },modifier=Modifier.fillMaxWidth()){Text(if(editingId != null) "Save account changes" else "Save account links",color=LocalContentColor.current)}
            if(accounts.isEmpty()) Text("No account links saved.")
            LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                items(accounts,key={it.id}) { item ->
                    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text(item.name,style=MaterialTheme.typography.titleMedium)
                        TextButton(onClick={editingId=item.id;name=item.name;links=item.links.joinToString("\n");note=item.note}){Text("Edit")}
                        item.links.forEach { link -> Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                            Text(link,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                            IconButton(onClick={clipboard.setText(AnnotatedString(link));message="Link copied."}){Icon(Icons.Outlined.ContentCopy,"Copy link")}
                        } }
                        if(item.note.isNotBlank()) Text(item.note)
                        TextButton(onClick={deleteId=item.id}){Text("Delete entry")}
                    } }
                }
            }
        }
    }
    deleteId?.let { id -> AlertDialog(onDismissRequest={deleteId=null},title={Text("Delete saved item?")},confirmButton={
        TextButton(onClick={
            if(tab==0){streams.removeAll{it.id==id};store.saveStreams(streams)}else{accounts.removeAll{it.id==id};store.saveAccounts(accounts)}
            if(editingId==id){editingId=null;name="";url="";links="";note=""}
            cloudUserId?.let { userId -> scope.launch {
                val result = if(tab==0) cloud.restClient.deleteCustomStream(userId,id) else cloud.restClient.deleteCustomAccountLink(userId,id)
                message = if(result.isSuccess) "Deleted locally and from cloud." else "Deleted locally; cloud delete failed: ${result.exceptionOrNull()?.message}"
            } }
            deleteId=null;message="Deleted locally."
        }){Text("Delete")}
    },dismissButton={TextButton(onClick={deleteId=null}){Text("Cancel")}}) }
}
private fun validHttp(value:String)=runCatching { val u=java.net.URI(value); (u.scheme=="http"||u.scheme=="https")&&!u.host.isNullOrBlank() }.getOrDefault(false)
private fun checkPlaylist(address:String):String {
    var c:HttpURLConnection?=null
    return try { c=(URL(address).openConnection() as HttpURLConnection).apply { connectTimeout=8000;readTimeout=8000;setRequestProperty("Range","bytes=0-1024") }
        val code=c.responseCode
        if(code !in 200..299) "Playlist test failed: HTTP $code."
        else if(c.inputStream.bufferedReader().use{it.readLine().orEmpty()}.startsWith("#EXTM3U")) "Playlist is reachable and has an HLS header."
        else "URL responded, but did not return an M3U8 header."
    } catch(e:Exception) { "Playlist test failed: ${e.message ?: "network error"}." } finally { c?.disconnect() }
}
