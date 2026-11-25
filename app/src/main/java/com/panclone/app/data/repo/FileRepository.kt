package com.panclone.app.data.repo

import com.panclone.app.data.model.PanFile
import com.panclone.app.data.model.ShareResponse
import com.panclone.app.data.net.PanApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 文件仓库：封装接口调用，把 errno 翻成中文提示，并把"登录失效"单独标出来。
 */
class FileRepository(private val api: PanApi) {

    sealed interface Result<out T> {
        data class Ok<T>(val data: T) : Result<T>
        data class Err(val message: String, val authFailed: Boolean = false) : Result<Nothing>
    }

    suspend fun list(
        dir: String,
        page: Int = 1,
        num: Int = 200,
        order: String = "name",
        desc: Boolean = false,
    ): Result<List<PanFile>> = withContext(Dispatchers.IO) {
        val resp = api.list(dir, page, num, order, if (desc) 1 else 0)
        when {
            resp.errno == 0 -> Result.Ok(resp.list)
            else -> Result.Err(
                api.errnoMessage(resp.errno, resp.showMsg),
                api.isAuthError(resp.errno),
            )
        }
    }

    suspend fun search(key: String, dir: String): Result<List<PanFile>> = withContext(Dispatchers.IO) {
        val resp = api.search(key, dir)
        if (resp.errno == 0) Result.Ok(resp.list)
        else Result.Err(api.errnoMessage(resp.errno, resp.showMsg), api.isAuthError(resp.errno))
    }

    suspend fun createFolder(dir: String, name: String): Result<Unit> = withContext(Dispatchers.IO) {
        val r = api.createFolder(dir, name)
        if (r.errno == 0) Result.Ok(Unit)
        else Result.Err(api.errnoMessage(r.errno, r.showMsg), api.isAuthError(r.errno))
    }

    suspend fun rename(path: String, newName: String, isDir: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        val r = api.rename(path, newName, isDir)
        if (r.errno == 0) Result.Ok(Unit)
        else Result.Err(api.errnoMessage(r.errno, r.showMsg), api.isAuthError(r.errno))
    }

    suspend fun moveOrCopy(paths: List<String>, dest: String, copy: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val r = api.moveOrCopy(paths, dest, copy)
            if (r.errno == 0) Result.Ok(Unit)
            else Result.Err(api.errnoMessage(r.errno, r.showMsg), api.isAuthError(r.errno))
        }

    suspend fun delete(paths: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        val r = api.delete(paths)
        if (r.errno == 0) Result.Ok(Unit)
        else Result.Err(api.errnoMessage(r.errno, r.showMsg), api.isAuthError(r.errno))
    }

    suspend fun share(fsIds: List<Long>, period: Int, pwd: String): Result<ShareResponse> =
        withContext(Dispatchers.IO) {
            val r = api.createShare(fsIds, period = period, pwd = pwd)
            if (r.errno == 0) Result.Ok(r)
            else Result.Err(api.errnoMessage(r.errno, r.showMsg), api.isAuthError(r.errno))
        }

    suspend fun modifyShare(shareId: Long, fsIds: List<Long>, period: Int, pwd: String): Result<ShareResponse> =
        withContext(Dispatchers.IO) {
            val r = api.modifyShare(shareId, fsIds, period, pwd)
            if (r.errno == 0) Result.Ok(r)
            else Result.Err(api.errnoMessage(r.errno, r.showMsg), api.isAuthError(r.errno))
        }

    suspend fun dlink(path: String): Result<String> = withContext(Dispatchers.IO) {
        val url = api.locatedownload(path)
        if (url.isNotBlank()) Result.Ok(url) else Result.Err("获取直链失败")
    }

    companion object {
        /** "NAME"/"TIME"/"SIZE"/"TYPE" -> SortField；非法值回退 NAME */
        fun parseSort(v: String): com.panclone.app.ui.screen.files.SortField =
            runCatching { com.panclone.app.ui.screen.files.SortField.valueOf(v) }
                .getOrDefault(com.panclone.app.ui.screen.files.SortField.NAME)
    }
}
