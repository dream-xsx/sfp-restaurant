package com.cheffoodie.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.cheffoodie.app.data.StickerSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 保存图片/表情包到系统相册的统一入口。
 * 返回 save(bytes, label, mime)：Android 10+ 直接写 MediaStore；旧系统缺权限时先弹一次授权，允许后接着保存。
 */
@Composable
internal fun rememberGallerySaver(onResult: (Boolean) -> Unit): (ByteArray, String, String) -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onResult)
    var pending by remember { mutableStateOf<Triple<ByteArray, String, String>?>(null) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val p = pending
        pending = null
        if (granted && p != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { StickerSaver.save(ctx, p.first, p.second, p.third) }
                latest(ok)
            }
        } else if (!granted) {
            latest(false)
        }
    }
    return { bytes, label, mime ->
        if (StickerSaver.needsPermission(ctx)) {
            pending = Triple(bytes, label, mime)
            permLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { StickerSaver.save(ctx, bytes, label, mime) }
                latest(ok)
            }
        }
    }
}
