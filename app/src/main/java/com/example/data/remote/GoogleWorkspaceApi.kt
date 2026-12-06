package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.File
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class SpreadsheetMetadataResponse(
    val spreadsheetId: String? = null,
    val properties: SpreadsheetProperties? = null,
    val sheets: List<SheetItem>? = null
)

@JsonClass(generateAdapter = true)
data class SpreadsheetProperties(
    val title: String? = null
)

@JsonClass(generateAdapter = true)
data class SheetItem(
    val properties: SheetProperties? = null
)

@JsonClass(generateAdapter = true)
data class SheetProperties(
    val sheetId: Int? = null,
    val title: String? = null
)

@JsonClass(generateAdapter = true)
data class BatchUpdateSpreadsheetRequest(
    val requests: List<SheetUpdateRequest>
)

@JsonClass(generateAdapter = true)
data class SheetUpdateRequest(
    val addSheet: AddSheetRequest? = null
)

@JsonClass(generateAdapter = true)
data class AddSheetRequest(
    val properties: AddSheetProperties
)

@JsonClass(generateAdapter = true)
data class AddSheetProperties(
    val title: String
)

@JsonClass(generateAdapter = true)
data class BatchGetValuesResponse(
    val spreadsheetId: String? = null,
    val valueRanges: List<ValueRangeDto>? = null
)

@JsonClass(generateAdapter = true)
data class ValueRangeDto(
    val range: String? = null,
    val majorDimension: String? = "ROWS",
    val values: List<List<String>>? = null
)

@JsonClass(generateAdapter = true)
data class BatchUpdateValuesRequest(
    val valueInputOption: String = "RAW",
    val data: List<ValueRangeDto>
)

@JsonClass(generateAdapter = true)
data class ClearValuesRequest(
    val ranges: List<String>
)

@JsonClass(generateAdapter = true)
data class GoogleUserInfo(
    val sub: String? = null,
    val name: String? = null,
    val email: String? = null,
    val picture: String? = null
)

@JsonClass(generateAdapter = true)
data class DriveUploadResponse(
    val id: String? = null,
    val name: String? = null,
    val webViewLink: String? = null,
    val thumbnailLink: String? = null
)

@JsonClass(generateAdapter = true)
data class DriveFileMetadata(
    val name: String,
    val parents: List<String>,
    @Json(name = "mimeType") val mimeType: String = "image/jpeg"
)

interface GoogleSheetsService {
    @GET("v4/spreadsheets/{spreadsheetId}")
    suspend fun getSpreadsheetMetadata(
        @Header("Authorization") bearerToken: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Query("fields") fields: String = "spreadsheetId,properties.title,sheets.properties"
    ): Response<SpreadsheetMetadataResponse>

    @POST("v4/spreadsheets/{spreadsheetId}:batchUpdate")
    suspend fun batchUpdateSpreadsheet(
        @Header("Authorization") bearerToken: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Body request: BatchUpdateSpreadsheetRequest
    ): Response<Map<String, Any>>

    @GET("v4/spreadsheets/{spreadsheetId}/values:batchGet")
    suspend fun batchGetValues(
        @Header("Authorization") bearerToken: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Query("ranges") ranges: List<String>
    ): Response<BatchGetValuesResponse>

    @POST("v4/spreadsheets/{spreadsheetId}/values:batchClear")
    suspend fun batchClearValues(
        @Header("Authorization") bearerToken: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Body request: ClearValuesRequest
    ): Response<Map<String, Any>>

    @POST("v4/spreadsheets/{spreadsheetId}/values:batchUpdate")
    suspend fun batchUpdateValues(
        @Header("Authorization") bearerToken: String,
        @Path("spreadsheetId") spreadsheetId: String,
        @Body request: BatchUpdateValuesRequest
    ): Response<Map<String, Any>>
}

interface GoogleUserInfoService {
    @GET("oauth2/v3/userinfo")
    suspend fun getUserInfo(
        @Header("Authorization") bearerToken: String
    ): Response<GoogleUserInfo>
}

class GoogleWorkspaceNetworkClient(
    private val onBytesTransferred: ((txBytes: Long, rxBytes: Long, isPhotoUpload: Boolean, isSyncCall: Boolean) -> Unit)? = null
) {
    private val moshi = com.squareup.moshi.Moshi.Builder().build()

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            val url = request.url.toString()
            val reqBytes = (request.body?.contentLength()?.takeIf { it > 0L } ?: 0L) +
                request.headers.byteCount() + url.length.toLong()
            val response = chain.proceed(request)
            val contentLen = response.body?.contentLength() ?: -1L
            val rxBytes = (if (contentLen > 0L) contentLen else response.peekBody(2L * 1024L * 1024L).bytes().size.toLong()) +
                response.headers.byteCount()
            val isAppsScript = url.contains("script.google.com") || url.contains("script.googleusercontent.com")
            val isUpload = url.contains("upload/drive/v3/files") || (isAppsScript && reqBytes > 64_000L)
            val isSheets = url.contains("sheets.googleapis.com") || isAppsScript
            onBytesTransferred?.invoke(reqBytes, rxBytes, isUpload, isSheets)
            response
        }
        .build()

    val sheetsService: GoogleSheetsService = Retrofit.Builder()
        .baseUrl("https://sheets.googleapis.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(GoogleSheetsService::class.java)

    val userInfoService: GoogleUserInfoService = Retrofit.Builder()
        .baseUrl("https://www.googleapis.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(GoogleUserInfoService::class.java)

    fun uploadImageToDrive(
        accessToken: String,
        folderId: String,
        fileName: String,
        imageFile: File
    ): Result<DriveUploadResponse> {
        return try {
            val metadataAdapter = moshi.adapter(DriveFileMetadata::class.java)
            val metadataJson = metadataAdapter.toJson(
                DriveFileMetadata(
                    name = fileName,
                    parents = listOf(folderId),
                    mimeType = "image/jpeg"
                )
            )
            val boundary = "pcrs_drive_boundary_${System.currentTimeMillis()}"
            val imageBytes = imageFile.readBytes()

            val headerPart = buildString {
                append("--$boundary\r\n")
                append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                append(metadataJson)
                append("\r\n--$boundary\r\n")
                append("Content-Type: image/jpeg\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)
            val closingPart = "\r\n--$boundary--".toByteArray(Charsets.UTF_8)

            val fullPayload = ByteArray(headerPart.size + imageBytes.size + closingPart.size)
            System.arraycopy(headerPart, 0, fullPayload, 0, headerPart.size)
            System.arraycopy(imageBytes, 0, fullPayload, headerPart.size, imageBytes.size)
            System.arraycopy(closingPart, 0, fullPayload, headerPart.size + imageBytes.size, closingPart.size)

            val body: RequestBody = fullPayload.toRequestBody("multipart/related; boundary=$boundary".toMediaType())
            val request = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,webViewLink,thumbnailLink")
                .addHeader("Authorization", "Bearer $accessToken")
                .post(body)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException("Drive upload failed (${response.code}): ${rawBody.take(200)}"))
                }
                val parsed = moshi.adapter(DriveUploadResponse::class.java).fromJson(rawBody)
                    ?: return Result.failure(IllegalStateException("Invalid Drive response"))
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
