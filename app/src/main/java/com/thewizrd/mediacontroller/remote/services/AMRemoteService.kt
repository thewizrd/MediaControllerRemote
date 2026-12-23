package com.thewizrd.mediacontroller.remote.services

import com.thewizrd.mediacontroller.remote.model.AMRemoteCommand
import com.thewizrd.mediacontroller.remote.model.ArtworkResponse
import com.thewizrd.mediacontroller.remote.model.PlayerStateResponse
import com.thewizrd.mediacontroller.remote.model.ServerInfoResponse
import com.thewizrd.mediacontroller.remote.model.SessionInfo
import com.thewizrd.mediacontroller.remote.model.http.createRetrofitBuilder
import okhttp3.ResponseBody
import retrofit2.Call
import retrofit2.create
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Streaming

interface AMRemoteService {
    @GET("api/am-remote/playerState")
    fun getPlayerState(@Query("includeArtwork") includeArtwork: Boolean = false): Call<PlayerStateResponse>

    @GET("api/am-remote/artwork")
    fun getArtwork(): Call<ArtworkResponse>

    @POST("api/am-remote/command")
    fun sendPlayerCommand(@Body @AMRemoteCommand command: String): Call<Unit>

    @GET("api/am-remote/ping")
    fun ping(): Call<Unit>

    @GET("api/am-remote/subscribe")
    @Streaming
    fun subscribeToEvents(): Call<ResponseBody>

    @POST("api/am-remote/volume")
    fun updateVolume(@Body volume: Float): Call<Unit>

    @POST("api/am-remote/mute")
    fun setMute(@Body mute: Boolean): Call<Unit>

    @POST("api/am-remote/playbackPosition")
    fun updatePlaybackPosition(@Body positionInSeconds: Double): Call<Unit>

    @GET("api/am-remote/sessions")
    fun getSessions(): Call<List<SessionInfo>>

    @POST("api/am-remote/activeSession")
    fun setActiveSession(@Body sessionId: String): Call<Unit>

    @GET("api/am-remote/serverInfo")
    fun getServerInfo(): Call<ServerInfoResponse>
}

fun createAMRemoteService(serviceBaseUrl: String): AMRemoteService {
    return createRetrofitBuilder()
        .baseUrl(serviceBaseUrl)
        .build()
        .create()
}