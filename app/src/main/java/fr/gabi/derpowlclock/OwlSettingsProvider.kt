package fr.gabi.derpowlclock

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

object OwlSettingsContract {
    const val AUTHORITY = "fr.gabi.derpowlclock.settings"
    const val METHOD_GET_SETTINGS = "getSettings"

    private val uri = Uri.parse("content://$AUTHORITY")

    fun read(context: Context): OwlSettings? {
        val bundle = context.contentResolver.call(uri, METHOD_GET_SETTINGS, null, null) ?: return null
        return OwlSettings.fromBundle(bundle)
    }
}

class OwlSettingsProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != OwlSettingsContract.METHOD_GET_SETTINGS) return null
        val appContext = context ?: return null
        return OwlPreferences(appContext).toSettings().toBundle()
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?
    ): Int = 0
}
