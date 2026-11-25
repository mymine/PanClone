package com.panclone.app.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PanFile(
    @SerialName("fs_id") val fsId: Long = 0,
    @SerialName("path") val path: String = "",
    @SerialName("server_filename") val name: String = "",
    @SerialName("size") val size: Long = 0,
    @SerialName("server_mtime") val mtime: Long = 0,
    @SerialName("server_ctime") val ctime: Long = 0,
    @SerialName("isdir") val isDir: Int = 0,
    @SerialName("md5") val md5: String = "",
    @SerialName("category") val category: Int = 0,
    @SerialName("thumbs") val thumbs: Thumbs? = null,
) {
    val isDirectory: Boolean get() = isDir == 1
}

@Serializable
data class Thumbs(
    @SerialName("url1") val url1: String = "",
    @SerialName("url2") val url2: String = "",
    @SerialName("url3") val url3: String = "",
)

@Serializable
data class FileListResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("list") val list: List<PanFile> = emptyList(),
    @SerialName("guid") val guid: Int = 0,
    @SerialName("request_id") val requestId: Long = 0,
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class QuotaResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("total") val total: Long = 0,
    @SerialName("used") val used: Long = 0,
    @SerialName("request_id") val requestId: Long = 0,
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class UserInfoResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("baidu_name") val baiduName: String = "",
    @SerialName("netdisk_name") val netdiskName: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
    @SerialName("vip_type") val vipType: Int = 0,
    @SerialName("uk") val uk: Long = 0,
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class DlinkResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("dlink") val dlink: List<DlinkItem> = emptyList(),
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class DlinkItem(
    @SerialName("fs_id") val fsId: Long = 0,
    @SerialName("dlink") val dlink: String = "",
)

@Serializable
data class ShareResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("link") val link: String = "",
    @SerialName("shorturl") val shortUrl: String = "",
    @SerialName("pwd") val pwd: String = "",
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class SimpleResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("show_msg") val showMsg: String = "",
    @SerialName("request_id") val requestId: Long = 0,
)

/** 传输任务状态 */
enum class TransferState { PENDING, RUNNING, PAUSED, DONE, FAILED }

enum class TransferKind { DOWNLOAD, UPLOAD }

data class TransferTask(
    val id: String,
    val kind: TransferKind,
    val name: String,
    val remotePath: String,
    val localPath: String,
    val size: Long = 0,
    val done: Long = 0,
    val state: TransferState = TransferState.PENDING,
    val error: String = "",
) {
    val progress: Float get() = if (size <= 0) 0f else (done.toFloat() / size).coerceIn(0f, 1f)
}

/** 深浅色模式 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** /api/filemetas 响应：含带签名的 dlink */
@Serializable
data class FileMetasResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("info") val info: List<FileMetaInfo> = emptyList(),
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class FileMetaInfo(
    @SerialName("fs_id") val fsId: Long = 0,
    @SerialName("path") val path: String = "",
    @SerialName("server_filename") val name: String = "",
    @SerialName("size") val size: Long = 0,
    @SerialName("dlink") val dlink: String? = null,
    @SerialName("md5") val md5: String = "",
)
