package app.vahter.assistant.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import app.vahter.assistant.ui.Ink
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.vahter.assistant.App
import app.vahter.assistant.R
import app.vahter.assistant.actions.Immich
import app.vahter.assistant.actions.ImmichLink
import app.vahter.assistant.actions.Launch
import app.vahter.assistant.actions.Registry
import app.vahter.assistant.brain.HermesBrain
import app.vahter.assistant.core.Policy
import app.vahter.assistant.tr
import app.vahter.assistant.ui.Group
import app.vahter.assistant.ui.Ic
import app.vahter.assistant.ui.Item
import app.vahter.assistant.ui.MNote
import app.vahter.assistant.ui.PrimaryButton
import app.vahter.assistant.ui.ScrollPage
import app.vahter.assistant.ui.StatusItem
import app.vahter.assistant.ui.Sw
import app.vahter.assistant.ui.TopBar

/**
 * «Фото и видео»: где Вахтёр ищет снимки. В телефоне — по дате, альбому и геометке, без сети. В облаке — свой сервер
 * Immich: по смыслу и людям; подключается адресом и ключом только на чтение (ключ — в защищённом хранилище).
 */
@Composable
fun PhotosPage(a: MainActivity) {
    val app = App.instance
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val state by app.conversation.state.collectAsState()
    val keyV by app.keyVersion.collectAsState()
    @Suppress("UNUSED_VARIABLE") val r = a.resumed.intValue // перечитать доступы после системного окна
    val link = remember(keyV, state.settings.immichUrl) { app.immichLink() }
    var url by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    fun toggle(id: String) {
        val p = Registry.policy(state.settings, id)
        app.conversation.updateSettings { it.copy(policy = it.policy + (id to if (p == Policy.OFF) Policy.AUTO else Policy.OFF)) }
    }

    TopBar(tr(R.string.reg_photos), tr(R.string.photos_subtitle), onBack = a::back)
    ScrollPage {
        Group(tr(R.string.photos_phone_h)) {
            val t = Registry.byId("photos.search")
            val on = Registry.policy(state.settings, t.id) != Policy.OFF
            Item(tr(R.string.photos_phone), tr(R.string.photos_phone_sub), end = { Sw(on) }) { toggle(t.id) }
            val miss = Registry.runtimeMissing(a, t)
            if (on) {
                if (miss.isEmpty()) Item(tr(R.string.photos_access), tr(R.string.photos_access_ok))
                else Item(tr(R.string.photos_access), tr(R.string.photos_access_no), trailing = tr(R.string.act_allow)) { Launch.askPermissions(a, miss) }
            }
        }
        MNote(tr(R.string.photos_phone_note), Modifier.padding(start = 26.dp, end = 22.dp, top = 4.dp, bottom = 12.dp))

        Group(tr(R.string.photos_cloud_h)) {
            // Знак Immich одним цветом — чтобы было видно, что это за сервер.
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_immich), null, Modifier.size(34.dp), tint = Ink.ink)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(tr(if (link == null) R.string.photos_cloud_about else R.string.photos_cloud_name), fontSize = 17.sp, lineHeight = 22.sp, color = Ink.ink)
                    Text(tr(R.string.photos_cloud_about_sub), fontSize = 13.sp, lineHeight = 17.sp, color = Ink.soft, modifier = Modifier.padding(top = 2.dp))
                }
            }
            if (link == null) {
                Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) {
                    Field(url, tr(R.string.immich_addr_ph), bad = status?.first == false && url.isNotEmpty() && !url.startsWith("https://")) { url = it.trim(); status = null }
                    Spacer(Modifier.height(8.dp))
                    Field(key, tr(R.string.immich_key_ph), paste = { clipboard.getText()?.text?.trim()?.let { key = it; status = null } }) { key = it.trim(); status = null }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                        PrimaryButton(tr(if (checking) R.string.key_checking else R.string.hermes_connect), enabled = !checking && url.length > 8 && key.length > 10) {
                            val l = ImmichLink(url.trimEnd('/'), key)
                            checking = true; status = null
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { Immich.check(l) }
                                checking = false; status = res.ok to res.text
                                if (res.ok) { app.setImmich(l); url = ""; key = "" }
                            }
                        }
                    }
                    StatusLine(checking, status.takeIf { it?.first == false }, "Immich")
                }
            } else {
                LaunchedEffect(link) {
                    checking = true
                    val res = withContext(Dispatchers.IO) { Immich.check(link) }
                    checking = false; status = res.ok to res.text
                }
                val st = status
                if (checking || st == null) StatusItem(null, tr(R.string.conn_checking))
                else StatusItem(st.first, if (st.first) st.second else tr(R.string.conn_bad, st.second))
                Item(tr(R.string.set_brain_url), HermesBrain.host(link.url))
                Item(tr(R.string.photos_cloud_search), tr(R.string.photos_cloud_search_sub),
                    end = { Sw(Registry.policy(state.settings, "photos.cloud") != Policy.OFF) }) { toggle("photos.cloud") }
                Item(tr(R.string.hermes_disconnect), tr(R.string.immich_disconnect_sub), chevron = false) { app.setImmich(null); status = null }
            }
        }
        MNote(tr(if (link == null) R.string.photos_cloud_note else R.string.photos_cloud_note_on), Modifier.padding(start = 26.dp, end = 22.dp, top = 4.dp, bottom = 20.dp))
    }
}
