package com.example.bugtracker.data.remote

import retrofit2.Response
import retrofit2.http.*

data class IssueDto(
    val id: Long? = null, val clientId: String, val title: String, val description: String,
    val priority: String, val status: String, val createdAt: Long, val updatedAt: Long
)

interface IssueApi {
    @GET("issues") suspend fun list(): List<IssueDto>
    @POST("issues") suspend fun create(@Body dto: IssueDto): IssueDto
    @PUT("issues/{id}") suspend fun update(@Path("id") id: Long, @Body dto: IssueDto): IssueDto
    @DELETE("issues/{id}") suspend fun delete(@Path("id") id: Long): Response<Unit>
}
