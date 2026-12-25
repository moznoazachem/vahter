package app.vahter.assistant.voice

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import app.vahter.assistant.pisar.model.ModelConfig
import app.vahter.assistant.pisar.model.ModelManager
import java.io.FileNotFoundException

/**
 * Модель GigaAM v4 для Гига Писаря: Вахтёр поставили первым — Писарь при запуске копирует файлы отсюда, а не качает 172 МБ
 * заново (share/ModelAdoption.kt в Писаре). Только чтение, только четыре файла модели, только доверенной подписи ([Trust]).
 *   call("status") -> ready: Boolean;  openFile(content://…model/<имя файла>) -> файл
 */
class ModelShareProvider : ContentProvider() {
    override fun onCreate() = true
    private fun guard() { if (!Trust.uidTrusted(context!!, Binder.getCallingUid())) throw SecurityException("Not a trusted app") }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        guard()
        return if (method == "status") Bundle().apply { putBoolean("ready", ModelManager(context!!).isNewInstalled()) } else null
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        guard()
        val name = uri.lastPathSegment
        if (mode != "r" || name == null || name !in ModelConfig.FILES.keys) throw FileNotFoundException()
        val m = ModelManager(context!!)
        if (!m.isNewInstalled()) throw FileNotFoundException()
        return ParcelFileDescriptor.open(m.file(name), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
