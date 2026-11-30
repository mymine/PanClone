package com.panclone.app.data.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

object StringIntSerializer : KSerializer<Int> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("StringInt", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Int {
        val element = decoder.decodeSerializableValue(JsonElement.serializer())
        return element.toString().trim('"').toIntOrNull() ?: -1
    }
}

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
data class ShareResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("link") val link: String = "",
    @SerialName("shorturl") val shortUrl: String = "",
    @SerialName("pwd") val pwd: String = "",
    @SerialName("shareid") val shareId: Long = 0,
    @SerialName("qrcodeurl") val qrcodeUrl: String = "",
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class VipProduct(
    @SerialName("cluster") val cluster: String = "",
    @SerialName("detail_cluster") val detailCluster: String = "",
    @SerialName("product_type") val productType: String = "",
    @SerialName("start_time") val startTime: Long = 0,
    @SerialName("expired_time") val expiredTime: Long = 0,
)

@Serializable
data class VipQueryResponse(
    @SerialName("current_product_v2") val current: VipProduct? = null,
    @SerialName("previous_product") val previous: VipProduct? = null,
) {
    val vipActive: Boolean
        get() = current != null && current.productType.isNotBlank() &&
            current.expiredTime > System.currentTimeMillis() / 1000
    val isSvip: Boolean get() = vipActive && current?.detailCluster == "svip"
}

@Serializable
data class SimpleResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("show_msg") val showMsg: String = "",
    @SerialName("request_id") val requestId: Long = 0,
    @SerialName("authwidget") val authwidget: VerifyWidget? = null,
    @SerialName("verify_scene") val verifyScene: Int = 0,
    @SerialName("taskid") val taskId: Long = 0,
)

// ---------------- 外部分享链接（/share/list 等） ----------------

@Serializable
data class ShareFile(
    @SerialName("fs_id") val fsId: Long = 0,
    @SerialName("path") val path: String = "",
    @SerialName("server_filename") val name: String = "",
    @SerialName("size") val size: Long = 0,
    @SerialName("isdir") val isDir: Int = 0,
    @SerialName("category") val category: Int = 0,
    @SerialName("md5") val md5: String = "",
    @SerialName("server_mtime") val mtime: Long = 0,
    @SerialName("thumbs") val thumbs: Thumbs? = null,
) {
    val isDirectory: Boolean get() = isDir == 1
}

@Serializable
data class ShareListResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("list") val list: List<ShareFile> = emptyList(),
    // 根目录响应里分享 ID 的字段名是 share_id，子目录偶尔回 shareid，两种都接
    @SerialName("shareid") val shareIdRaw: JsonElement? = null,
    @SerialName("share_id") val shareIdSnake: JsonElement? = null,
    @SerialName("uk") val ukRaw: JsonElement? = null,
    @SerialName("sign") val sign: String = "",
    @SerialName("timestamp") val timestamp: Long = 0,
    @SerialName("title") val title: String = "",
    @SerialName("show_msg") val showMsg: String = "",
    @SerialName("errmsg") val errMsg: String = "",
) {
    val shareId: Long
        get() = listOfNotNull(shareIdRaw, shareIdSnake)
            .firstNotNullOfOrNull { it.jsonPrimitive.content.toLongOrNull() } ?: 0

    val uk: Long
        get() = ukRaw?.let { runCatching { it.jsonPrimitive.content.toLongOrNull() }.getOrNull() } ?: 0

    val message: String
        get() = showMsg.ifBlank { errMsg }
}

@Serializable
enum class TransferState { PENDING, RUNNING, PAUSED, DONE, FAILED }

@Serializable
enum class TransferKind { DOWNLOAD, UPLOAD }

@Serializable
data class TransferTask(
    val id: String,
    val kind: TransferKind,
    val name: String,
    val remotePath: String,
    val localPath: String,
    val size: Long = 0,
    val thumb: String = "",
    val directUrl: String = "",
    /** 分享直链专用：BDUSS+BDCLND Cookie，普通下载为空 */
    val cookies: String = "",
    val sourceUri: String = "",
    val done: Long = 0,
    val doneAt: Long = 0,
    val state: TransferState = TransferState.PENDING,
    val error: String = "",
) {
    val progress: Float get() = if (size <= 0) 0f else (done.toFloat() / size).coerceIn(0f, 1f)
}

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
data class CategoryListResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("info") val list: List<PanFile> = emptyList(),
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class RecycleItem(
    @SerialName("fs_id") val fsId: Long = 0,
    @SerialName("server_filename") val name: String = "",
    @SerialName("path") val path: String = "",
    @SerialName("size") val size: Long = 0,
    @SerialName("isdir") val isDir: Int = 0,
    @SerialName("category") val category: Int = 0,
    @SerialName("server_ctime") val ctime: Long = 0,
    @SerialName("server_mtime") val mtime: Long = 0,
    @SerialName("leftTime") val leftTime: Int = 0,
    @SerialName("md5") val md5: String = "",
    @SerialName("thumbs") val thumbs: Thumbs? = null,
) {
    val isDirectory: Boolean get() = isDir == 1
}

@Serializable
data class RecycleListResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("list") val list: List<RecycleItem> = emptyList(),
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class ShareRecord(
    @SerialName("shareId") val shareId: Long = 0,
    @SerialName("shortlink") val shortlink: String = "",
    @SerialName("shorturl") val shorturl: String = "",
    @SerialName("passwd") val passwd: String = "",
    @SerialName("typicalPath") val typicalPath: String = "",
    @SerialName("fsIds") val fsIds: List<Long> = emptyList(),
    @SerialName("ctime") val ctime: Long = 0,
    @SerialName("expiredType") val expiredType: Int = 0,
    @SerialName("expiredTime") val expiredTime: Long = 0,
    @SerialName("lastExpireTime") val lastExpireTime: Long = 0,
    @SerialName("vCnt") val vCnt: Int = 0,
    @SerialName("status") val status: Int = 0,
    @SerialName("typicalCategory") val typicalCategory: Int = 0,
) {
    val fileName: String get() = typicalPath.substringAfterLast('/')
}

@Serializable
data class ShareRecordResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("count") val count: Int = 0,
    @SerialName("list") val list: List<ShareRecord> = emptyList(),
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class VerifyWidget(
    @SerialName("saferand") val saferand: String = "",
    @SerialName("safesign") val safesign: String = "",
    @SerialName("safetpl") val safetpl: String = "",
)

@Serializable
data class TemplateVariableResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("result") val result: TemplateVariables? = null,
    @SerialName("show_msg") val showMsg: String = "",
)

@Serializable
data class TemplateVariables(
    @SerialName("bdstoken") val bdstoken: String = "",
    @SerialName("token") val token: String = "",
    @SerialName("uk") val uk: Long = 0,
)

@Serializable
data class VerifyApiResponse(
    @Serializable(with = StringIntSerializer::class) @SerialName("errno") val errno: Int = -1,
    @SerialName("msg") val msg: String = "",
    @SerialName("data") val data: VerifyMethods? = null,
    @SerialName("forgot") val forgot: String = "",
    @SerialName("ppAuthName") val ppAuthName: String = "",
    /** 本轮验证会话票据：send / check 都用它作 authtoken */
    @SerialName("verifytoken") val verifytoken: String = "",
    @SerialName("authsid") val authsid: String = "",
    @SerialName("token") val token: String = "",
) {
    val isSuccess: Boolean get() = errno == 110000 || errno == 0
}

@Serializable
data class VerifyMethods(
    @SerialName("mobile") val mobile: String = "",
    @SerialName("email") val email: String = "",
    @SerialName("original_mobile") val originalMobile: String = "",
)

@Serializable
data class VerifyPublicKey(
    @Serializable(with = StringIntSerializer::class) @SerialName("errno") val errno: Int = -1,
    @SerialName("pubkey") val pubkey: String = "",
    @SerialName("key") val key: String = "",
)

@Serializable
data class VerifyActionResponse(
    @Serializable(with = StringIntSerializer::class) @SerialName("errno") val errno: Int = -1,
    @SerialName("msg") val msg: String = "",
    @SerialName("authsid") val authsid: String = "",
    @SerialName("verifytoken") val verifytoken: String = "",
    @SerialName("channel_id") val channelId: String = "",
) {
    val isSuccess: Boolean get() = errno == 110000 || errno == 0
}

/** 离线下载任务（/rest/2.0/services/cloud_dl）。字段在响应里多半是字符串，统一按 JsonElement 读。 */
@Serializable
data class CloudDlTask(
    @SerialName("task_id") val taskIdRaw: JsonElement? = null,
    @SerialName("status") val statusRaw: JsonElement? = null,
    @SerialName("file_size") val fileSizeRaw: JsonElement? = null,
    @SerialName("finished_size") val finishedSizeRaw: JsonElement? = null,
    @SerialName("create_time") val createTimeRaw: JsonElement? = null,
    @SerialName("save_path") val savePath: String = "",
    @SerialName("source_url") val sourceUrl: String = "",
    @SerialName("task_name") val taskName: String = "",
) {
    private fun JsonElement?.num(): Long =
        this?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L

    val taskId: Long get() = taskIdRaw.num()
    val status: Int get() = statusRaw.num().toInt()

    /** -1 表示接口没给状态 */
    val statusCode: Int get() = if (statusRaw == null) -1 else status
    val fileSize: Long get() = fileSizeRaw.num()
    val finishedSize: Long get() = finishedSizeRaw.num()
    val createTime: Long get() = createTimeRaw.num()

    val displayName: String
        get() = taskName.ifBlank {
            sourceUrl.substringBefore('?').trimEnd('/').substringAfterLast('/').ifBlank { "离线任务" }
        }

    val progress: Float
        get() = if (fileSize <= 0) 0f else (finishedSize.toFloat() / fileSize).coerceIn(0f, 1f)

    val isRunning: Boolean get() = statusCode == 1
    val isFinished: Boolean get() = statusCode == 0

    val statusText: String
        get() = when (statusCode) {
            0 -> "已完成"
            1 -> "下载中"
            2 -> "系统错误"
            3 -> "资源不存在"
            4 -> "下载超时"
            5 -> "下载失败"
            6 -> "空间不足"
            7 -> "已取消"
            else -> "未知状态"
        }
}

@Serializable
data class CloudDlListResponse(
    @SerialName("errno") val errnoRaw: JsonElement? = null,
    @SerialName("errmsg") val errmsg: String = "",
    @SerialName("error_msg") val errorMsg: String = "",
    @SerialName("task_info") val taskInfo: List<CloudDlTask> = emptyList(),
) {
    val errno: Int get() = errnoRaw?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
    val message: String get() = errmsg.ifBlank { errorMsg }
}
