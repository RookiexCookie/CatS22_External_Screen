package com.android.s22present

import android.Manifest
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.content.ContextCompat

object ContactHelper {

    private val DIALER_PACKAGES = setOf(
        "org.codeaurora.dialer",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.android.phone",
        "com.android.server.telecom",
        "com.qti.confuridialer"
    )

    private val WHATSAPP_PACKAGES = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b"
    )

    private fun getCharSequence(extras: Bundle, key: String): String {
        return extras.getCharSequence(key)?.toString()?.trim() ?: ""
    }

    private fun queryPhoneLookup(context: Context, number: String): String? {
        try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number)
            )
            val projection = arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME)
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    if (nameIndex != -1) {
                        val name = cursor.getString(nameIndex)
                        if (!name.isNullOrBlank()) {
                            return name.trim()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("S22ContactHelper", "PhoneLookup query failed for '$number'", e)
        }
        return null
    }

    /**
     * Resolves a contact name from a raw title or phone number.
     * If the title already contains letters (e.g. "Pratham", "Harsh Bhaiya"), it is returned as-is.
     * If it is a phone number, it queries ContactsContract.PhoneLookup for a saved contact name.
     * If no contact name is found, it returns the original number.
     */
    fun resolveName(context: Context, rawNumberOrTitle: String): String {
        val clean = rawNumberOrTitle.trim()
        if (clean.isEmpty()) return ""

        // If it already has letters, it is already a resolved name (e.g. "Pratham")
        if (clean.any { it.isLetter() }) {
            return clean
        }

        // If it's a number (digits, +, -, spaces), query ContactsContract
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            // First try raw number query
            var name = queryPhoneLookup(context, clean)
            
            // If not found, try stripped digits only (e.g. "+91 91420 81459" -> "+919142081459")
            if (name == null) {
                val digitsOnly = clean.replace(Regex("[^0-9+]"), "")
                if (digitsOnly.isNotEmpty() && digitsOnly != clean) {
                    name = queryPhoneLookup(context, digitsOnly)
                }
            }

            if (!name.isNullOrBlank()) {
                Log.i("S22ContactHelper", "Resolved number '$clean' -> '$name'")
                return name
            }
        }

        // Return number if no contact name exists in address book
        Log.i("S22ContactHelper", "No contact name found for '$clean', using number")
        return clean
    }

    /**
     * Checks if this notification represents an incoming or ongoing phone/WhatsApp call.
     */
    fun isCallNotification(sbn: StatusBarNotification): Boolean {
        val pkg = sbn.packageName
        val category = sbn.notification.category
        val extras = sbn.notification.extras
        val template = getCharSequence(extras, Notification.EXTRA_TEMPLATE)
        val text = getCharSequence(extras, Notification.EXTRA_TEXT).lowercase()
        val title = getCharSequence(extras, Notification.EXTRA_TITLE).lowercase()

        val isDialer = DIALER_PACKAGES.contains(pkg)
        val isWhatsApp = WHATSAPP_PACKAGES.contains(pkg)

        if (category == Notification.CATEGORY_CALL) {
            return true
        }

        if (template.contains("CallStyle", ignoreCase = true)) {
            return true
        }

        // Check action buttons for call actions (Answer, Decline, Reject)
        val actions = sbn.notification.actions
        val hasCallActions = actions?.any { action ->
            val actionTitle = action.title?.toString()?.lowercase() ?: ""
            actionTitle.contains("answer") || actionTitle.contains("decline") || actionTitle.contains("reject")
        } ?: false

        if (hasCallActions && (isDialer || isWhatsApp)) {
            return true
        }

        if (isDialer && (sbn.isOngoing || text.contains("calling") || text.contains("incoming") || text.contains("call") || title.contains("call"))) {
            return true
        }

        if (isWhatsApp) {
            if (text.contains("incoming voice call") ||
                text.contains("incoming video call") ||
                text.contains("incoming call") ||
                text.contains("ringing") ||
                text.contains("ongoing call") ||
                title.contains("whatsapp call") ||
                (hasCallActions && sbn.isOngoing)
            ) {
                return true
            }
        }

        if (text.contains("incoming call") || text.contains("incoming voice call") || text.contains("incoming video call")) {
            return true
        }

        return false
    }

    /**
     * Checks if this notification represents a missed call.
     */
    fun isMissedCallNotification(sbn: StatusBarNotification): Boolean {
        val category = sbn.notification.category
        if (category == Notification.CATEGORY_MISSED_CALL) {
            return true
        }

        val text = getCharSequence(sbn.notification.extras, Notification.EXTRA_TEXT).lowercase()
        val isDialerOrWhatsApp = DIALER_PACKAGES.contains(sbn.packageName) || WHATSAPP_PACKAGES.contains(sbn.packageName)
        if (isDialerOrWhatsApp && text.contains("missed")) {
            return true
        }

        return false
    }

    /**
     * Extracts caller name and subtitle (e.g. "Incoming Call", "WhatsApp Call") from notification.
     */
    fun getCallInfo(context: Context, sbn: StatusBarNotification): Pair<String, String> {
        val extras = sbn.notification.extras
        var rawTitle = getCharSequence(extras, Notification.EXTRA_TITLE)
        if (rawTitle.isEmpty()) {
            rawTitle = getCharSequence(extras, Notification.EXTRA_TITLE_BIG)
        }
        if (rawTitle.isEmpty()) {
            rawTitle = getCharSequence(extras, "android.title")
        }

        val rawText = getCharSequence(extras, Notification.EXTRA_TEXT).ifEmpty {
            getCharSequence(extras, "android.text")
        }

        val isWhatsApp = WHATSAPP_PACKAGES.contains(sbn.packageName)
        var callerCandidate = rawTitle

        // Handle case where title is just generic "WhatsApp" or "Incoming Call"
        val isGenericTitle = callerCandidate.isEmpty() ||
            callerCandidate.equals("WhatsApp", ignoreCase = true) ||
            callerCandidate.equals("WhatsApp Business", ignoreCase = true) ||
            callerCandidate.equals("Incoming Call", ignoreCase = true) ||
            callerCandidate.equals("Ongoing Call", ignoreCase = true) ||
            callerCandidate.equals("Call", ignoreCase = true) ||
            callerCandidate.equals("Phone", ignoreCase = true)

        if (isGenericTitle) {
            val fromIndex = rawText.indexOf("from ", ignoreCase = true)
            if (fromIndex != -1 && fromIndex + 5 < rawText.length) {
                callerCandidate = rawText.substring(fromIndex + 5).trim()
            } else if (rawText.isNotEmpty() && !rawText.contains("call", ignoreCase = true)) {
                callerCandidate = rawText
            }
        }

        // Android 9+ Person parcelable fallback
        if (callerCandidate.isEmpty() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            val person = extras.getParcelable<android.app.Person>(Notification.EXTRA_CALL_PERSON)
            if (person?.name != null && person.name!!.isNotEmpty()) {
                callerCandidate = person.name.toString().trim()
            }
        }

        val resolvedName = resolveName(context, callerCandidate)
        val textLower = rawText.lowercase()

        val callType = when {
            isMissedCallNotification(sbn) -> "Missed Call"
            isWhatsApp && textLower.contains("video") -> "WhatsApp Video"
            isWhatsApp -> "WhatsApp"
            textLower.contains("ongoing") || textLower.contains("in call") -> "Phone Call"
            else -> "Incoming"
        }

        return Pair(resolvedName, callType)
    }
}
