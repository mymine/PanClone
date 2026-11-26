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
data class ShareResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("link") val link: String = "",
    @SerialName("shorturl") val shortUrl: String = "",
    @SerialName("pwd") val pwd: String = "",
    @SerialName("shareid") val shareId: Long = 0,
    @SerialName("qrcodeurl") val qrcodeUrl: String = "",
    @SerialName("show_msg") val showMsg: String = "",
)

/** 会员产品（当前/历史） */
@Serializable
data class VipProduct(
    @SerialName("cluster") val cluster: String = "",
    @SerialName("detail_cluster") val detailCluster: String = "",
    @SerialName("product_type") val productType: String = "",
    @SerialName("start_time") val startTime: Long = 0,
    @SerialName("expired_time") val expiredTime: Long = 0,
)

/** /rest/2.0/membership/user?method=query 响应 */
@Serializable
data class VipQueryResponse(
    @SerialName("current_product_v2") val current: VipProduct? = null,
    @SerialName("previous_product") val previous: VipProduct? = null,
) {
    /** 当前是否会员（未到期） */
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
    /** errno=132 风控验证时服务端下发的组件参数 */
    @SerialName("authwidget") val authwidget: VerifyWidget? = null,
    @SerialName("verify_scene") val verifyScene: Int = 0,
    @SerialName("taskid") val taskId: Long = 0,
)

/** 传输任务状态 */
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
    /** 第三方分享上传时的源 URI（原位读取，不复制到缓存）。 */
    val sourceUri: String = "",
    val done: Long = 0,
    /** 完成时间（秒），已完成组内按此倒序 */
    val doneAt: Long = 0,
    val state: TransferState = TransferState.PENDING,
    val error: String = "",
) {
    val progress: Float get() = if (size <= 0) 0f else (done.toFloat() / size).coerceIn(0f, 1f)
}

/** 深浅色模式 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }



// ==================== 音频分类列表（/api/categorylist） ====================

/** /api/categorylist 用 info 字段承载文件列表，复用 PanFile 结构。 */
@Serializable
data class CategoryListResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("info") val list: List<PanFile> = emptyList(),
    @SerialName("show_msg") val showMsg: String = "",
)

// ==================== 回收站（/api/recycle/*） ====================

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

// ==================== 分享记录（/share/record） ====================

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

// ==================== 风控强制验证（errno=132） ====================

/** errno=132 响应里的 authwidget 参数 */
@Serializable
data class VerifyWidget(
    @SerialName("saferand") val saferand: String = "",
    @SerialName("safesign") val safesign: String = "",
    @SerialName("safetpl") val safetpl: String = "",
)

/** /api/gettemplatevariable 取回的完整变量（含 bdstoken + token） */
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

/** /v2/sapi/authwidgetverify?action=getapi 返回 */
@Serializable
data class VerifyApiResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("msg") val msg: String = "",
    @SerialName("data") val data: VerifyMethods? = null,
    @SerialName("forgot") val forgot: String = "",
) {
    val isSuccess: Boolean get() = errno == 110000 || errno == 0
}

@Serializable
data class VerifyMethods(
    @SerialName("mobile") val mobile: String = "",
    @SerialName("email") val email: String = "",
    @SerialName("original_mobile") val originalMobile: String = "",
)

/** /v2/getpublickey 返回（RSA 加密短信验证码用） */
@Serializable
data class VerifyPublicKey(
    @SerialName("pubkey") val pubkey: String = "",
    @SerialName("key") val key: String = "",
)

/** /v2/sapi/authwidgetverify?action=send / check 通用返回 */
@Serializable
data class VerifyActionResponse(
    @SerialName("errno") val errno: Int = -1,
    @SerialName("msg") val msg: String = "",
    @SerialName("authsid") val authsid: String = "",
    @SerialName("verifytoken") val verifytoken: String = "",
    @SerialName("channel_id") val channelId: String = "",
) {
    val isSuccess: Boolean get() = errno == 110000 || errno == 0
}
