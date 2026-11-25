package com.panclone.app.data.repo

import com.panclone.app.data.model.PanFile
import com.panclone.app.data.net.PanApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 文件仓库：封装列表/操作接口，并把 errno 翻译成中文错误信息。
 */
class FileRepository(private val api: PanApi) {

    sealed interface Result<out T> {
        data class Ok<T>(val data: T) : Result<T>
        data class Err(val message: String, val authFailed: Boolean = false) : Result<Nothing>
    }

    suspend fun list(dir: String, page: Int = 1, num: Int = 100, order: String = "name", desc: Boolean = false): Result<List<PanFile>> =
        withContext(Dispatchers.IO) {
            val resp = api.list(dir, page, num, order, if (desc) 1 else 0)
            when {
                resp.errno == 0 -> Result.Ok(resp.list)
                api.isAuthError(resp.errno) -> Result.Err("登录已失效，请重新登录", authFailed = true)
                resp.errno == -9 -> Result.Err("目录不存在")
                else -> Result.Err(resp.showMsg.ifBlank { "加载失败（${resp.errno}）" })
            }
        }

    suspend fun search(key: String, dir: String): Result<List<PanFile>> = withContext(Dispatchers.IO) {
        val resp = api.search(key, dir)
        if (resp.errno == 0) Result.Ok(resp.list)
        else Result.Err(resp.showMsg.ifBlank { "搜索失败（${resp.errno}）" }, api.isAuthError(resp.errno))
    }

    suspend fun createFolder(dir: String, name: String): Result<Unit> = withContext(Dispatchers.IO) {
        val r = api.createFolder(dir, name)
        if (r.errno == 0) Result.Ok(Unit)
        else Result.Err(r.showMsg.ifBlank { "创建失败（${r.errno}）" }, api.isAuthError(r.errno))
    }

    suspend fun rename(path: String, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val newPath = path.substringBeforeLast('/') + "/" + newName
        val body = """[{"path":"${esc(path)}","newname":"${esc(newName)}","newpath":"${esc(newPath)}"}]"""
        val r = api.fileManager("rename", body)
        if (r.errno == 0) Result.Ok(Unit)
        else Result.Err(r.showMsg.ifBlank { "重命名失败（${r.errno}）" }, api.isAuthError(r.errno))
    }

    suspend fun moveOrCopy(paths: List<String>, dest: String, copy: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = paths.joinToString(",", "[", "]") {
                """{"path":"${esc(it)}","dest":"${esc(dest)}","newname":"${esc(it.substringAfterLast('/'))}"}"""
            }
            val r = api.fileManager(if (copy) "copy" else "move", body)
            if (r.errno == 0) Result.Ok(Unit)
            else Result.Err(r.showMsg.ifBlank { "操作失败（${r.errno}）" }, api.isAuthError(r.errno))
        }

    suspend fun delete(paths: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        val r = api.delete(paths)
        if (r.errno == 0) Result.Ok(Unit)
        else Result.Err(r.showMsg.ifBlank { "删除失败（${r.errno}）" }, api.isAuthError(r.errno))
    }

    suspend fun share(paths: List<String>, withPassword: Boolean): Result<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            val r = api.createShare(paths, period = 0, pwd = if (withPassword) "1234" else "")
            if (r.errno == 0) Result.Ok(r.shortUrl.ifBlank { r.link } to r.pwd)
            else Result.Err(r.showMsg.ifBlank { "创建分享失败（${r.errno}）" }, api.isAuthError(r.errno))
        }

    suspend fun dlink(fsId: Long): Result<String> = withContext(Dispatchers.IO) {
        val list = api.dlink(listOf(fsId))
        list.firstOrNull()?.let { Result.Ok(it) } ?: Result.Err("获取直链失败，可能登录已失效")
    }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
