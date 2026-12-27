package com.nuvio.tv.data.remote.api

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.DELETE
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** https://www.deepbrid.com/api-docs. The guide does not show every answer in full, so they are read leniently. */
interface DeepbridApi {
    @GET("user")
    suspend fun getUser(@Header("Authorization") authorization: String): Response<ResponseBody>

    @FormUrlEncoded
    @POST("torrents/add")
    suspend fun addMagnet(
        @Header("Authorization") authorization: String,
        @Field("magnet") magnet: String
    ): Response<ResponseBody>

    @GET("torrents/info")
    suspend fun torrent(
        @Header("Authorization") authorization: String,
        @Query("id") id: String
    ): Response<ResponseBody>

    @GET("torrents/info")
    suspend fun listTorrents(@Header("Authorization") authorization: String): Response<ResponseBody>

    @DELETE("torrents/delete/{id}")
    suspend fun deleteTorrent(
        @Header("Authorization") authorization: String,
        @Path("id") id: String
    ): Response<ResponseBody>
}
