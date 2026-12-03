package com.example

import com.example.data.PdfVaultRestUploader
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfVaultRestUploaderPayloadTest {

    private val moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    @Suppress("UNCHECKED_CAST")
    @Test
    fun chunkCommitBody_matchesFirestoreRulesSchemaExactly() {
        val docName = "projects/gen-lang-client-0346979795/databases/db1/documents/pdf_vault/mat_abc123/chunks/chunk_0"
        val json = PdfVaultRestUploader.buildPdfChunkCommitBody(
            documentName = docName,
            materialId = "mat_abc123",
            chunkIndex = 0L,
            payloadBase64 = "JVBERi0xLjQ="
        )
        val parsed = mapAdapter.fromJson(json)
        assertNotNull(parsed)
        val writes = parsed!!["writes"] as List<Map<String, Any?>>
        assertEquals(1, writes.size)

        val write = writes.first()
        val update = write["update"] as Map<String, Any?>
        assertEquals(docName, update["name"])

        val fields = update["fields"] as Map<String, Map<String, Any?>>
        assertEquals(setOf("materialId", "chunkIndex", "payloadBase64"), fields.keys)
        assertEquals("mat_abc123", fields["materialId"]?.get("stringValue"))
        assertEquals("0", fields["chunkIndex"]?.get("integerValue"))
        assertEquals("JVBERi0xLjQ=", fields["payloadBase64"]?.get("stringValue"))

        val transforms = write["updateTransforms"] as List<Map<String, Any?>>
        assertEquals(1, transforms.size)
        assertEquals("updatedAt", transforms.first()["fieldPath"])
        assertEquals("REQUEST_TIME", transforms.first()["setToServerValue"])
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun studyMaterialCreateAndReplaceCommitBodies_matchFirestoreRulesSchema() {
        val docName = "projects/gen-lang-client-0346979795/databases/db1/documents/study_materials/mat_abc123"
        val createJson = PdfVaultRestUploader.buildStudyMaterialCommitBody(
            documentName = docName,
            isReplacingExisting = false,
            universityId = "uoa",
            programmeId = "ba",
            academicYearId = "ba_y2",
            semesterId = "ba_y2_s3",
            subjectId = "sub_med_hist",
            productId = "PROD_MAT_ABC123",
            category = "PYQ",
            storagePath = "protected_pdfs/mat_abc123/document.pdf",
            title = "MED his III Sem ( 2nd year )",
            description = "Previous year paper",
            priceInr = 0L,
            materialType = "PYQ",
            isFree = true,
            examYear = "2024",
            pageCount = 58L,
            fileSizeBytes = 1310720L,
            chunkCount = 5L,
            sha256Checksum = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            published = true,
            uploadedBy = "admin_uid_1"
        )
        val createParsed = mapAdapter.fromJson(createJson)!!
        val createWrite = (createParsed["writes"] as List<Map<String, Any?>>).first()
        val createFields = (createWrite["update"] as Map<String, Any?>)["fields"] as Map<String, Map<String, Any?>>
        assertEquals("0", createFields["priceInr"]?.get("integerValue"))
        assertEquals(true, createFields["isFree"]?.get("booleanValue"))
        assertEquals("58", createFields["pageCount"]?.get("integerValue"))
        assertEquals("5", createFields["chunkCount"]?.get("integerValue"))
        val createTransforms = createWrite["updateTransforms"] as List<Map<String, Any?>>
        assertEquals(setOf("createdAt", "updatedAt"), createTransforms.map { it["fieldPath"] }.toSet())

        val replaceJson = PdfVaultRestUploader.buildStudyMaterialCommitBody(
            documentName = docName,
            isReplacingExisting = true,
            universityId = "uoa",
            programmeId = "ba",
            academicYearId = "ba_y2",
            semesterId = "ba_y2_s3",
            subjectId = "sub_med_hist",
            productId = "PROD_MAT_ABC123",
            category = "NOTES",
            storagePath = "protected_pdfs/mat_abc123/document.pdf",
            title = "Updated Notes",
            description = "Updated description",
            priceInr = 49L,
            materialType = "NOTES",
            isFree = false,
            examYear = "",
            pageCount = 24L,
            fileSizeBytes = 650000L,
            chunkCount = 3L,
            sha256Checksum = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
            published = true,
            uploadedBy = "admin_uid_1"
        )
        val replaceParsed = mapAdapter.fromJson(replaceJson)!!
        val replaceWrite = (replaceParsed["writes"] as List<Map<String, Any?>>).first()
        val mask = replaceWrite["updateMask"] as Map<String, Any?>
        val fieldPaths = mask["fieldPaths"] as List<String>
        assertTrue(fieldPaths.contains("chunkCount"))
        assertTrue(!fieldPaths.contains("createdAt"))
        val currentDoc = replaceWrite["currentDocument"] as Map<String, Any?>
        assertEquals(true, currentDoc["exists"])
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun r2StoragePathAndWorkerErrors_areValidatedAccurately() {
        assertTrue(PdfVaultRestUploader.isR2StoragePath("r2://edusangam-pdfs/pdfs/mat_123.pdf"))
        assertTrue(PdfVaultRestUploader.isR2StoragePath("R2://edusangam-pdfs/pdfs/mat_123.pdf"))
        assertTrue(!PdfVaultRestUploader.isR2StoragePath("protected_pdfs/mat_123/document.pdf"))
        assertTrue(!PdfVaultRestUploader.isR2StoragePath(""))
        assertTrue(!PdfVaultRestUploader.isR2StoragePath(null))

        val docName = "projects/gen-lang-client-0346979795/databases/db1/documents/study_materials/mat_r2_01"
        val r2Json = PdfVaultRestUploader.buildStudyMaterialCommitBody(
            documentName = docName,
            isReplacingExisting = false,
            universityId = "uoa",
            programmeId = "ba",
            academicYearId = "ba_y1",
            semesterId = "ba_y1_s1",
            subjectId = "sub_hist",
            productId = "PROD_MAT_R2_01",
            category = "NOTES",
            storagePath = "r2://edusangam-pdfs/pdfs/mat_r2_01.pdf",
            title = "Ancient History Unit 1",
            description = "Stored in Cloudflare R2",
            priceInr = 29L,
            materialType = "NOTES",
            isFree = false,
            examYear = "",
            pageCount = 42L,
            fileSizeBytes = 12_500_000L,
            chunkCount = 1L,
            sha256Checksum = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
            published = true,
            uploadedBy = "admin_uid_1"
        )
        val parsed = mapAdapter.fromJson(r2Json)!!
        val write = (parsed["writes"] as List<Map<String, Any?>>).first()
        val fields = (write["update"] as Map<String, Any?>)["fields"] as Map<String, Map<String, Any?>>
        assertEquals("r2://edusangam-pdfs/pdfs/mat_r2_01.pdf", fields["storagePath"]?.get("stringValue"))
        assertEquals("1", fields["chunkCount"]?.get("integerValue"))

        val r2NotConfigured = PdfVaultRestUploader.parseWorkerErrorMessage(
            503,
            """{"error":"PDF storage bucket not bound","code":"R2_NOT_CONFIGURED"}"""
        )
        assertTrue(r2NotConfigured.contains("edusangam-pdfs"))

        val purchaseRequired = PdfVaultRestUploader.parseWorkerErrorMessage(
            403,
            """{"error":"Purchase required","code":"PURCHASE_REQUIRED"}"""
        )
        assertTrue(purchaseRequired.contains("Purchase verification is required"))
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun userProfileCreateCommitBody_matchesFirestoreRulesSchema() {
        val docName = "projects/gen-lang-client-0346979795/databases/db1/documents/users/uid_aditi_123"
        val json = PdfVaultRestUploader.buildUserProfileCreateCommitBody(
            documentName = docName,
            uid = "uid_aditi_123",
            email = "advikat22@gmail.com",
            fullName = "Aditi Thakur",
            phone = "",
            programmePref = "Bachelor of Arts (BA)",
            role = "student",
            registeredDeviceId = "dev_abcdef0123456789abcdef0123456789abcdef01",
            registeredDeviceName = "Xiaomi 23076PC4BI (Android 14)",
            activeSessionId = "sess_1234567890abcdef12345678"
        )
        val parsed = mapAdapter.fromJson(json)!!
        val write = (parsed["writes"] as List<Map<String, Any?>>).first()
        val update = write["update"] as Map<String, Any?>
        assertEquals(docName, update["name"])
        val currentDoc = write["currentDocument"] as Map<String, Any?>
        assertEquals(false, currentDoc["exists"])

        val fields = update["fields"] as Map<String, Map<String, Any?>>
        assertEquals("uid_aditi_123", fields["userId"]?.get("stringValue"))
        assertEquals("advikat22@gmail.com", fields["email"]?.get("stringValue"))
        assertEquals("Aditi Thakur", fields["fullName"]?.get("stringValue"))
        assertEquals("student", fields["role"]?.get("stringValue"))
        assertEquals("active", fields["accountStatus"]?.get("stringValue"))
        assertEquals("0", fields["deviceResetCount"]?.get("integerValue"))
        assertEquals("Bachelor of Arts (BA)", fields["programmePref"]?.get("stringValue"))
        assertEquals(
            "dev_abcdef0123456789abcdef0123456789abcdef01",
            fields["activeDeviceId"]?.get("stringValue")
        )
        assertEquals(
            "Xiaomi 23076PC4BI (Android 14)",
            fields["activeDeviceName"]?.get("stringValue")
        )
        assertEquals("single_active_session", fields["sessionMode"]?.get("stringValue"))
        assertTrue(!fields.containsKey("phone"))

        val transforms = write["updateTransforms"] as List<Map<String, Any?>>
        assertEquals(
            setOf("sessionStartedAt", "createdAt", "updatedAt", "lastLoginAt"),
            transforms.map { it["fieldPath"] }.toSet()
        )
    }
}
