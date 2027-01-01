package app.m3e.patches.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    val APPLE_MUSIC = Compatibility(
        name = "Apple Music",
        packageName = "com.apple.android.music",
        apkFileType = ApkFileType.APKM,
        appIconColor = 0xFA243C,
        targets = listOf(AppTarget(version = "7.1.0", minSdk = 32)),
    )
}
