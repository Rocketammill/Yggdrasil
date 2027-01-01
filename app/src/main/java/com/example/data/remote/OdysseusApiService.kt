package com.example.data.remote

import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Streaming

/**
 * Retrofit contract for connecting Yggdrasil to a self-hosted Odysseus backend.
 * Any compatible REST/SSE server implementing these endpoints can be plugged in
 * via Settings without changing app UI or repository code.
 */
interface OdysseusApiService {

    @GET("api/health")
    suspend fun health(): Response<HealthResponseDto>

    @GET("api/notebooks")
    suspend fun listNotebooks(): Response<List<NotebookDto>>

    @POST("api/notebooks")
    suspend fun createNotebook(
        @Body request: CreateNotebookRequestDto
    ): Response<NotebookDto>

    @DELETE("api/notebooks/{notebookId}")
    suspend fun deleteNotebook(
        @Path("notebookId") notebookId: String
    ): Response<Unit>

    @Multipart
    @POST("api/notebooks/{notebookId}/sources")
    suspend fun uploadSource(
        @Path("notebookId") notebookId: String,
        @Part file: MultipartBody.Part,
        @Part("title") title: RequestBody
    ): Response<Unit>

    @POST("api/notebooks/{notebookId}/summary")
    suspend fun generateSummary(
        @Path("notebookId") notebookId: String,
        @Body request: SummaryRequestDto
    ): Response<SummaryResponseDto>

    @GET("api/cookbook/models")
    suspend fun fetchCookbookModels(): Response<CookbookCatalogResponseDto>

    @Streaming
    @POST("api/notebooks/{notebookId}/chat/stream")
    suspend fun streamChat(
        @Path("notebookId") notebookId: String,
        @Body request: ChatStreamRequestDto
    ): Response<ResponseBody>
}
