package com.example.ui.navigation

object Routes {
    // 1–4, 23: Onboarding & Auth
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val REGISTRATION = "registration"
    const val FORGOT_PASSWORD = "forgot_password"
    const val SUPER_ADMIN_LOGIN = "super_admin_login"

    // 5–11, 20: Home & Academic Hierarchy
    const val HOME = "home"
    const val UNIVERSITY_UOA = "university_allahabad"
    const val PROGRAMME_BA = "programme_ba"
    const val PROGRAMME_BSC = "programme_bsc"
    const val ACADEMIC_YEARS = "academic_years/{programmeId}"
    const val SEMESTERS = "semesters/{programmeId}/{yearId}"
    const val SUBJECTS = "subjects/{programmeId}/{yearId}/{semesterId}"
    const val FREE_PYQS = "free_pyqs"
    const val COMING_SOON = "coming_soon"

    // 12–15: Paid PDF, Checkout, Payment Status & Secure Reader
    const val PDF_DETAILS = "pdf_details/{materialId}"
    const val CHECKOUT = "checkout/{materialId}"
    const val PAYMENT_STATUS = "payment_status/{transactionId}"
    const val PDF_READER = "pdf_reader/{materialId}"

    // 16–19, 21–22: Library, History, Profile, Support Chat & Notifications
    const val MY_LIBRARY = "my_library"
    const val MY_PURCHASES = "my_purchases"
    const val PAYMENT_HISTORY = "payment_history"
    const val MY_PROFILE = "my_profile"
    const val ABOUT = "about_edusangam"
    const val CONTACT_SUPPORT = "contact_support"
    const val LIVE_CHAT = "live_chat"
    const val NOTIFICATIONS = "notifications"

    // 19B: BA-Only Free Study Material Library (separate from paid catalog)
    const val FREE_STUDY_LIBRARY = "free_study_library"
    const val FREE_LIBRARY_SUBJECT = "free_library_subject/{subjectId}"
    const val FREE_LIBRARY_PDF_READER = "free_library_pdf_reader/{materialId}"

    // 19C: App Guide (4-Slide Story Replay), Official AU Results, BA Syllabus, Important Updates & Flat Free Library
    const val APP_GUIDE = "app_guide"
    const val AU_RESULTS = "au_results"
    const val BA_SYLLABUS = "ba_syllabus"
    const val IMPORTANT_UPDATES = "important_updates"
    const val OPEN_FREE_LIBRARY = "open_free_library"
    const val REVISION_SERIES = "revision_series"

    // 24–26: Super Admin Owner Console, Broadcast Notifications & Chat Thread
    const val SUPER_ADMIN_DASHBOARD = "super_admin_dashboard"
    const val ADMIN_BROADCAST_NOTIFICATIONS = "admin_broadcast_notifications"
    const val ADMIN_CHAT_THREAD = "admin_chat_thread/{studentUid}"

    fun academicYears(programmeId: String) = "academic_years/$programmeId"
    fun semesters(programmeId: String, yearId: String) = "semesters/$programmeId/$yearId"
    fun subjects(programmeId: String, yearId: String, semesterId: String) = "subjects/$programmeId/$yearId/$semesterId"
    fun pdfDetails(materialId: String) = "pdf_details/$materialId"
    fun checkout(materialId: String) = "checkout/$materialId"
    fun paymentStatus(transactionId: String) = "payment_status/$transactionId"
    fun pdfReader(materialId: String) = "pdf_reader/$materialId"
    fun freeLibrarySubject(subjectId: String) = "free_library_subject/$subjectId"
    fun freeLibraryPdfReader(materialId: String) = "free_library_pdf_reader/$materialId"
    fun adminChatThread(studentUid: String) = "admin_chat_thread/$studentUid"
}
