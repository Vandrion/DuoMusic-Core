package com.maxrave.data.io

import com.maxrave.common.DesktopDataRoot
import java.io.File

fun getHomeFolderPath(
    additionalPath: List<String>
): String = System.getProperty("user.home").let {
    if (additionalPath.isEmpty()) {
        it
    } else {
        buildString {
            append(it)
            additionalPath.forEach { path ->
                append(File.separator).append(path)
            }
        }
    }
}

/**
 * 桌面数据目录(~/.duomusic)下的路径:数据库、设置、日志、同步备份一律从这里取。改名前的
 * ~/.simpmusic 会在第一次取路径时整体搬过来——搬家发生在任何路径被交出去之前,所以不会有
 * 谁还指着已经改名走的旧目录(曾出过:搬完后数据库按旧路径打不开,设置文件在旧路径被重建成空白)。
 */
fun getAppDataFolderPath(
    additionalPath: List<String> = emptyList()
): String = DesktopDataRoot.resolve(additionalPath).absolutePath
