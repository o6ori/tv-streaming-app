package com.nuvio.tv.data.remote.api

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query

/**
 * LinkSnappy has no public guide; these calls are the ones the open ResolveURL plugin for Kodi uses. After the sign-in
 * only the cookie is sent.
 */
interface LinkSnappyApi {
    @GET("AUTHENTICATE")
    suspend fun signIn(
        @Query("username") username: String,
        @Query("password") password: String
    ): Response<ResponseBody>

    @GET("torrents/HASHCHECK")
    suspend fun hashCheck(@Header("Cookie") cookie: String, @Query("hash") hash: String): Response<ResponseBody>

    @GET("torrents/ADDMAGNET")
    suspend fun addMagnet(@Header("Cookie") cookie: String, @Query("magnetlinks") magnet: String): Response<ResponseBody>

    @GET("torrents/START")
    suspend fun start(
        @Header("Cookie") cookie: String,
        @Query("tid") torrentId: String,
        @Query("fid") folderId: String = ""
    ): Response<ResponseBody>

    @GET("torrents/FILES")
    suspend fun files(@Header("Cookie") cookie: String, @Query("id") torrentId: String): Response<ResponseBody>
}
