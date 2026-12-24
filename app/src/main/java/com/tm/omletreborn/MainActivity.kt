package com.tm.omletreborn

import android.os.Bundle
import android.net.Uri
import android.app.AppOpsManager
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import coil.compose.AsyncImage
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.DataOutputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import org.json.JSONObject

private val Navy = Color(0xFF071426)
private val Panel = Color(0xFF10233D)
private val Blue = Color(0xFF168BFF)
private val Cyan = Color(0xFF36C5F0)
private val Muted = Color(0xFFA9B9CC)
private val PageBg = Color(0xFF050D19)

private const val OMLET_DEV_UID = "vIWSf5d8UkRgTvnyOWJNmN9lD0H3"

@Composable
private fun NameWithDevBadge(
    name: String,
    accountUid: String,
    nameColor: Color = Color.White,
    nameSize: androidx.compose.ui.unit.TextUnit = 13.sp,
    nameWeight: FontWeight = FontWeight.Bold
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(name.ifBlank { "Game thủ" }, color = nameColor, fontWeight = nameWeight, fontSize = nameSize)
        if (accountUid == OMLET_DEV_UID) {
            Text(
                "DEV",
                color = Color.White,
                fontSize = (nameSize.value - 3f).coerceAtLeast(9f).sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.background(Color(0xFF159447), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}


private const val OMLET_NOTIFICATION_CHANNEL = "omlet_updates"


private const val CLOUDINARY_CLOUD_NAME = "ds1ujedl"
private const val CLOUDINARY_UPLOAD_PRESET = "smpeovoa"
private const val CLOUDINARY_MAX_IMAGE_BYTES = 10 * 1024 * 1024

/**
 * Uploads a user-selected image using Cloudinary's unsigned preset.
 * No API key or API secret is embedded in the Android app.
 */
private suspend fun uploadImageToCloudinary(context: Context, uri: Uri): String =
    withContext(Dispatchers.IO) {
        val mimeType = context.contentResolver.getType(uri)?.takeIf { it.startsWith("image/") }
            ?: "image/jpeg"
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Không đọc được ảnh đã chọn.")
        if (bytes.isEmpty()) throw IllegalStateException("Ảnh trống hoặc không đọc được.")
        if (bytes.size > CLOUDINARY_MAX_IMAGE_BYTES) {
            throw IllegalStateException("Ảnh quá lớn. Hãy chọn ảnh dưới 10 MB.")
        }

        val boundary = "----OmletReborn" + UUID.randomUUID().toString().replace("-", "")
        val connection = (URL("https://api.cloudinary.com/v1_1/$CLOUDINARY_CLOUD_NAME/image/upload")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 45_000
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }

        try {
            DataOutputStream(connection.outputStream).use { output ->
                fun writeField(name: String, value: String) {
                    output.writeBytes("--$boundary\r\n")
                    output.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    output.write(value.toByteArray(Charsets.UTF_8))
                    output.writeBytes("\r\n")
                }
                writeField("upload_preset", CLOUDINARY_UPLOAD_PRESET)
                output.writeBytes("--$boundary\r\n")
                output.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"omlet_${UUID.randomUUID()}.jpg\"\r\n")
                output.writeBytes("Content-Type: $mimeType\r\n\r\n")
                output.write(bytes)
                output.writeBytes("\r\n--$boundary--\r\n")
                output.flush()
            }

            val status = connection.responseCode
            val responseStream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
            if (status !in 200..299) {
                val detail = response.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() } ?: "HTTP $status"
                throw IllegalStateException("Cloudinary từ chối tải ảnh: $detail")
            }
            response.optString("secure_url").takeIf { it.startsWith("https://") }
                ?: throw IllegalStateException("Cloudinary không trả về đường dẫn ảnh hợp lệ.")
        } finally {
            connection.disconnect()
        }
    }



private suspend fun uploadSocialMediaToCloudinary(context: Context, uri: Uri): Pair<String, String> =
    withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri).orEmpty()
        val resourceType = when {
            mime.startsWith("image/") -> "image"
            mime.startsWith("video/") -> "video"
            else -> throw IllegalArgumentException("Chỉ hỗ trợ ảnh hoặc video.")
        }
        val maxBytes = if (resourceType == "video") 50L * 1024 * 1024 else 10L * 1024 * 1024
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Không đọc được tệp đã chọn.")
        if (bytes.isEmpty()) throw IllegalStateException("Tệp trống.")
        if (bytes.size.toLong() > maxBytes) throw IllegalStateException(if (resourceType == "video") "Video phải nhỏ hơn 50 MB." else "Ảnh phải nhỏ hơn 10 MB.")
        val boundary = "----OmletSocial" + UUID.randomUUID().toString().replace("-", "")
        val connection = (URL("https://api.cloudinary.com/v1_1/$CLOUDINARY_CLOUD_NAME/auto/upload").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 25000; readTimeout = 120000
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        try {
            DataOutputStream(connection.outputStream).use { output ->
                output.writeBytes("--$boundary\r\n")
                output.writeBytes("Content-Disposition: form-data; name=\"upload_preset\"\r\n\r\n")
                output.write(CLOUDINARY_UPLOAD_PRESET.toByteArray(Charsets.UTF_8))
                output.writeBytes("\r\n--$boundary\r\n")
                output.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"omlet_media\"\r\n")
                output.writeBytes("Content-Type: $mime\r\n\r\n")
                output.write(bytes); output.writeBytes("\r\n--$boundary--\r\n"); output.flush()
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
            if (status !in 200..299) {
                val detail = response.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() } ?: "HTTP $status"
                throw IllegalStateException("Cloudinary từ chối media: $detail")
            }
            val secureUrl = response.optString("secure_url").takeIf { it.startsWith("https://") }
                ?: throw IllegalStateException("Cloudinary không trả về URL hợp lệ.")
            Pair(secureUrl, resourceType)
        } finally { connection.disconnect() }
    }

private suspend fun uploadAvatarBitmapToCloudinary(bitmap: android.graphics.Bitmap): String =
    withContext(Dispatchers.IO) {
        val maxSide = 1024
        val scale = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height).toFloat())
        val uploadBitmap = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1), true
        ) else bitmap
        val bytes = ByteArrayOutputStream().use { stream ->
            uploadBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 86, stream)
            stream.toByteArray()
        }
        if (uploadBitmap !== bitmap) uploadBitmap.recycle()
        if (bytes.isEmpty()) throw IllegalStateException("Không xử lý được ảnh đã căn chỉnh.")
        if (bytes.size > CLOUDINARY_MAX_IMAGE_BYTES) {
            throw IllegalStateException("Ảnh sau khi căn chỉnh vẫn quá lớn.")
        }
        val boundary = "----OmletAvatar" + UUID.randomUUID().toString().replace("-", "")
        val connection = (URL("https://api.cloudinary.com/v1_1/$CLOUDINARY_CLOUD_NAME/image/upload")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 45_000
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        try {
            DataOutputStream(connection.outputStream).use { output ->
                output.writeBytes("--$boundary\r\n")
                output.writeBytes("Content-Disposition: form-data; name=\"upload_preset\"\r\n\r\n")
                output.write(CLOUDINARY_UPLOAD_PRESET.toByteArray(Charsets.UTF_8))
                output.writeBytes("\r\n--$boundary\r\n")
                output.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"omlet_avatar.jpg\"\r\n")
                output.writeBytes("Content-Type: image/jpeg\r\n\r\n")
                output.write(bytes)
                output.writeBytes("\r\n--$boundary--\r\n")
                output.flush()
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
            if (status !in 200..299) {
                val detail = response.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() } ?: "HTTP $status"
                throw IllegalStateException("Cloudinary từ chối ảnh đại diện: $detail")
            }
            response.optString("secure_url").takeIf { it.startsWith("https://") }
                ?: throw IllegalStateException("Cloudinary không trả về URL ảnh hợp lệ.")
        } finally {
            connection.disconnect()
        }
    }

@Composable
private fun AvatarCropDialog(
    source: android.graphics.Bitmap,
    onDismiss: () -> Unit,
    onConfirm: (android.graphics.Bitmap) -> Unit
) {
    var zoom by remember(source) { mutableFloatStateOf(1f) }
    var offsetX by remember(source) { mutableFloatStateOf(0f) }
    var offsetY by remember(source) { mutableFloatStateOf(0f) }
    val cropSize = 280.dp
    val density = androidx.compose.ui.platform.LocalDensity.current
    val viewportPx = with(density) { cropSize.toPx() }
    val baseScale = viewportPx / minOf(source.width, source.height).toFloat()
    val displayedMax = maxOf(source.width, source.height) * baseScale * zoom
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = Panel) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Căn chỉnh ảnh đại diện", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Kéo ảnh để căn giữa, dùng hai ngón tay để phóng to hoặc thu nhỏ.", color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
                Box(
                    Modifier.size(cropSize).clip(CircleShape)
                        .border(3.dp, Cyan, CircleShape)
                        .pointerInput(source) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                zoom = (zoom * gestureZoom).coerceIn(1f, 5f)
                                val scaledMax = maxOf(source.width, source.height) * baseScale * zoom
                                val maxOffset = ((scaledMax - viewportPx) / 2f).coerceAtLeast(0f)
                                offsetX = (offsetX + pan.x).coerceIn(-maxOffset, maxOffset)
                                offsetY = (offsetY + pan.y).coerceIn(-maxOffset, maxOffset)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = source.asImageBitmap(),
                        contentDescription = "Căn chỉnh ảnh đại diện",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offsetX
                            translationY = offsetY
                        }
                    )
                }
                Slider(value = zoom, onValueChange = { value ->
                    zoom = value
                    val maxOffset = ((maxOf(source.width, source.height) * baseScale * zoom - viewportPx) / 2f).coerceAtLeast(0f)
                    offsetX = offsetX.coerceIn(-maxOffset, maxOffset)
                    offsetY = offsetY.coerceIn(-maxOffset, maxOffset)
                }, valueRange = 1f..5f)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Hủy") }
                    Button(onClick = {
                        val side = (minOf(source.width, source.height) / zoom).toInt().coerceAtLeast(1)
                        val centerX = source.width / 2f - offsetX / (baseScale * zoom)
                        val centerY = source.height / 2f - offsetY / (baseScale * zoom)
                        val left = (centerX - side / 2f).toInt().coerceIn(0, source.width - side)
                        val top = (centerY - side / 2f).toInt().coerceIn(0, source.height - side)
                        onConfirm(android.graphics.Bitmap.createBitmap(source, left, top, side, side))
                    }, modifier = Modifier.weight(1f)) { Text("Dùng ảnh này") }
                }
            }
        }
    }
}

private fun normalizeUsernameForSearch(value: String): String {
    val lower = value.lowercase(Locale.ROOT).replace('đ', 'd')
    return Normalizer.normalize(lower, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .trim()
}

private fun detectMinecraftVersion(context: Context): String {
    return try {
        @Suppress("DEPRECATION")
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(
                "com.mojang.minecraftpe",
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            context.packageManager.getPackageInfo("com.mojang.minecraftpe", 0)
        }
        info.versionName?.takeIf { it.isNotBlank() } ?: "Đã cài (không rõ phiên bản)"
    } catch (_: PackageManager.NameNotFoundException) {
        "Chưa cài Minecraft PE"
    } catch (_: Exception) {
        "Không đọc được phiên bản"
    }
}

private fun showOmletSystemNotification(context: Context, title: String, body: String, notificationId: Int) {
    if (Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= 26) {
        manager.createNotificationChannel(
            NotificationChannel(OMLET_NOTIFICATION_CHANNEL, "Thông báo Omlet Reborn", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Lời mời kết bạn và tin nhắn mới" }
        )
    }
    val openApp = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra("open_notifications", true)
    }
    val pending = PendingIntent.getActivity(
        context, notificationId, openApp,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, OMLET_NOTIFICATION_CHANNEL)
        else Notification.Builder(context)
    manager.notify(
        notificationId,
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
    )
}

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val presenceHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val presenceHeartbeat = object : Runnable {
        override fun run() {
            updatePresence(true)
            presenceHandler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { OmletApp(openNotificationsInitially = intent.getBooleanExtra("open_notifications", false)) }
    }

    private fun updatePresence(isOnline: Boolean) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseFirestore.getInstance().collection("userPresence").document(uid)
            .set(mapOf("uid" to uid, "online" to isOnline, "lastSeen" to FieldValue.serverTimestamp()),
                com.google.firebase.firestore.SetOptions.merge())
    }

    override fun onResume() {
        super.onResume()
        updatePresence(true)
        presenceHandler.removeCallbacks(presenceHeartbeat)
        presenceHandler.postDelayed(presenceHeartbeat, 30_000L)
        // Bong bóng luôn nổi trên các ứng dụng khác; không cần quyền Usage Access.
        if (android.provider.Settings.canDrawOverlays(this)) {
            val serviceIntent = android.content.Intent(this, ChatBubbleService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) startForegroundService(serviceIntent)
            else startService(serviceIntent)
        }
    }

    override fun onPause() {
        presenceHandler.removeCallbacks(presenceHeartbeat)
        updatePresence(false)
        super.onPause()
    }
}

@Composable
fun OmletApp(openNotificationsInitially: Boolean = false) {
    var chatConversationOpen by remember { mutableStateOf(false) }
    var page by remember {
        mutableStateOf(
            when {
                openNotificationsInitially -> "notifications"
                FirebaseAuth.getInstance().currentUser == null -> "login"
                else -> "home"
            }
        )
    }
    LaunchedEffect(page) { if (page != "chat") chatConversationOpen = false }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val firebaseApp = remember(context) {
        FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(context)
    }
    val authReady = firebaseApp != null
    var signedIn by remember { mutableStateOf(false) }
    var userEmail by remember { mutableStateOf("") }
    var unreadNotifications by remember { mutableStateOf(0) }
    val currentUid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()

    // Presence is owned exclusively by MainActivity lifecycle callbacks.
    // Do not write presence from Compose: recompositions/disposal can race
    // with onResume/onPause and incorrectly mark a background user online.

    LaunchedEffect(authReady) {
        if (authReady) {
            val user = FirebaseAuth.getInstance().currentUser
            signedIn = user != null
            userEmail = user?.email?.substringBefore("@").orEmpty()
        }
    }

    DisposableEffect(signedIn, currentUid) {
        if (!signedIn || currentUid.isBlank()) {
            unreadNotifications = 0
            onDispose { }
        } else {
            var firstSnapshot = true
            val registration = FirebaseFirestore.getInstance()
                .collection("users").document(currentUid).collection("notifications")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(50)
                .addSnapshotListener { snapshot, error ->
                    if (error == null && snapshot != null) {
                        unreadNotifications = snapshot.documents.count { it.getBoolean("read") != true }
                        if (!firstSnapshot) {
                            snapshot.documentChanges
                                .filter { it.type == com.google.firebase.firestore.DocumentChange.Type.ADDED }
                                .forEach { change ->
                                    val doc = change.document
                                    showOmletSystemNotification(
                                        context,
                                        doc.getString("title") ?: "Omlet Reborn",
                                        doc.getString("body") ?: "Bạn có thông báo mới.",
                                        doc.id.hashCode()
                                    )
                                }
                        }
                    }
                    firstSnapshot = false
                }
            onDispose { registration.remove() }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blue, secondary = Cyan, background = PageBg,
            surface = Panel, onBackground = Color.White, onSurface = Color.White
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = PageBg) {
            Column(Modifier.fillMaxSize()) {
                if (!(page == "chat" && chatConversationOpen)) Row(
                    Modifier.fillMaxWidth()
                        .background(Navy)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(48.dp).background(Blue, RoundedCornerShape(15.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.SportsEsports, null, tint = Color.White, modifier = Modifier.size(27.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Omlet Reborn", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                        Text("CỘNG ĐỒNG GAME THỦ", color = Cyan, fontSize = 9.sp, letterSpacing = 1.4.sp)
                    }
                    if (signedIn) {
                        Box {
                            IconButton(onClick = { page = "notifications" }) {
                                Icon(Icons.Default.Notifications, "Thông báo", tint = Color.White, modifier = Modifier.size(25.dp))
                            }
                            if (unreadNotifications > 0) {
                                Box(
                                    Modifier.align(Alignment.TopEnd)
                                        .padding(top = 3.dp, end = 2.dp)
                                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                                        .background(Color(0xFFE9475B), CircleShape)
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (unreadNotifications > 99) "99+" else unreadNotifications.toString(),
                                        color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = { page = "profile" }) {
                        Icon(Icons.Default.AccountCircle, "Tài khoản", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (page) {
                        "login" -> AuthPage(
                            email, { email = it }, password, { password = it }, message,
                            authReady, { message = it },
                            { authenticatedName ->
                                signedIn = true
                                userEmail = authenticatedName
                                message = ""
                                page = "home"
                            }
                        )
                        "rooms" -> RoomsPage(signedIn, userEmail, { page = "login" })
                        "create_post" -> FeedPage(signedIn, { page = "login" }, showCreateChooserOnOpen = true)
                        "chat" -> ChatPage(signedIn, { page = "login" }, { chatConversationOpen = it })
                        "notifications" -> NotificationsPage(signedIn, { page = "login" }, { page = "chat" })
                        "profile" -> ProfilePage(signedIn, userEmail, authReady,
                            { page = "login" }, {
                                if (authReady) FirebaseAuth.getInstance().signOut()
                                signedIn = false
                                userEmail = ""
                                page = "home"
                            })
                        else -> FeedPage(signedIn, { page = "login" })
                    }
                }

                if (!(page == "chat" && chatConversationOpen)) Row(
                    Modifier.fillMaxWidth()
                        .background(Navy)
                        .border(width = 1.dp, color = Color(0xFF132B4A))
                        .padding(horizontal = 5.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val navItems = listOf("home", "rooms", "create_post", "chat", "profile")
                    navItems.forEach { item ->
                        val selected = page == item || (page == "login" && item == "profile")
                        if (item == "create_post") {
                            Column(
                                Modifier.weight(1f).clickable { page = "create_post" },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    Modifier.size(52.dp)
                                        .shadow(10.dp, RoundedCornerShape(16.dp))
                                        .background(
                                            Brush.radialGradient(
                                                listOf(Color(0xFF63D7FF), Color(0xFF168BFF), Color(0xFF0754C7))
                                            ),
                                            RoundedCornerShape(16.dp)
                                        )
                                        .border(1.5.dp, Color.White.copy(alpha = .9f), RoundedCornerShape(16.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Add, "Đăng bài", tint = Color.White, modifier = Modifier.size(34.dp))
                                }
                                // Nút đăng bài chỉ hiển thị biểu tượng dấu cộng.
                            }
                        } else {
                            Column(
                                Modifier.weight(1f).clickable { page = item }.padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    Modifier.size(width = 48.dp, height = 34.dp)
                                        .background(
                                            if (selected) Brush.horizontalGradient(
                                                listOf(Color(0xFF0B2B4B), Color(0xFF123D66), Color(0xFF0B2B4B))
                                            ) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)),
                                            RoundedCornerShape(18.dp)
                                        )
                                        .then(
                                            if (selected) Modifier.border(1.dp, Cyan.copy(alpha = .55f), RoundedCornerShape(18.dp))
                                            else Modifier
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        when (item) {
                                            "home" -> Icons.Default.Home
                                            "rooms" -> Icons.Default.Groups
                                            "chat" -> Icons.Default.Chat
                                            else -> Icons.Default.Person
                                        },
                                        null,
                                        tint = if (selected) Cyan else Muted,
                                        modifier = Modifier.size(23.dp)
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    when (item) {
                                        "home" -> "Trang chủ"
                                        "rooms" -> "Cộng đồng"
                                        "chat" -> "Tin nhắn"
                                        else -> "Cá nhân"
                                    },
                                    color = if (selected) Cyan else Muted,
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun firebaseError(error: Exception?): String {
    val code = (error as? com.google.firebase.auth.FirebaseAuthException)?.errorCode.orEmpty()
    return when {
        code.contains("INVALID_EMAIL") -> "Địa chỉ email không hợp lệ."
        code.contains("EMAIL_ALREADY_IN_USE") -> "Email này đã được đăng ký."
        code.contains("WEAK_PASSWORD") -> "Mật khẩu quá yếu. Hãy dùng ít nhất 6 ký tự."
        code.contains("USER_NOT_FOUND") || code.contains("INVALID_LOGIN_CREDENTIALS") ->
            "Email hoặc mật khẩu không chính xác."
        code.contains("WRONG_PASSWORD") -> "Mật khẩu không chính xác."
        code.contains("NETWORK") -> "Không có kết nối mạng. Hãy thử lại."
        code.contains("OPERATION_NOT_ALLOWED") -> "Firebase chưa bật đăng nhập bằng Email/Mật khẩu."
        else -> "Không thể xác thực lúc này. Kiểm tra cấu hình Firebase và thử lại."
    }
}

@Composable
private fun HomePage(onExplore: () -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().background(PageBg).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().background(
                    androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF123B69), Navy)),
                    RoundedCornerShape(26.dp)
                ).padding(24.dp)
            ) {
                Text("OMLET REBORN • PHIÊN BẢN CỘNG ĐỒNG", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(18.dp))
                Text("Chơi Minecraft PE.\nKết nối bạn bè.", color = Color.White, fontSize = 30.sp, lineHeight = 37.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(12.dp))
                Text("Tìm đồng đội, tham gia phòng chơi và chia sẻ khoảnh khắc game của bạn.", color = Color(0xFFD2E1F3), fontSize = 14.sp, lineHeight = 21.sp)
                Spacer(Modifier.height(22.dp))
                Button(onClick = onExplore, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
                    Text("Khám phá phòng chơi")
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.ArrowForward, null)
                }
            }
        }
        item { Text("Khám phá Omlet", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold) }
        item { FeatureCard(Icons.Default.Groups, "Phòng chơi", "Tìm người chơi và lập nhóm Minecraft PE.", Blue) }
        item { FeatureCard(Icons.Default.Videocam, "Khoảnh khắc & phát trực tiếp", "Không gian chia sẻ video đang được phát triển.", Color(0xFF8057E8)) }
    }
}


private data class SocialPost(
    val id: String, val authorUid: String, val authorName: String, val text: String,
    val mediaUrl: String, val mediaType: String, val createdAt: com.google.firebase.Timestamp?
)

@Composable
private fun FeedPage(signedIn: Boolean, onLogin: () -> Unit, showCreateChooserOnOpen: Boolean = false) {
    val db = remember { FirebaseFirestore.getInstance() }
    val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var authorName by remember(uid) { mutableStateOf(FirebaseAuth.getInstance().currentUser?.email?.substringBefore("@").orEmpty()) }
    var posts by remember { mutableStateOf<List<SocialPost>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var feedError by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedType by remember { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    var uploadStatus by remember { mutableStateOf("") }
    var showCreateChooser by remember(showCreateChooserOnOpen) { mutableStateOf(showCreateChooserOnOpen) }
    var showVideoSwipe by remember { mutableStateOf(false) }
    var selectedVideoIndex by remember { mutableIntStateOf(0) }
    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            if (mime.startsWith("image/") || mime.startsWith("video/")) {
                selectedUri = uri; selectedType = if (mime.startsWith("video/")) "video" else "image"; uploadStatus = ""
            } else uploadStatus = "Hãy chọn tệp ảnh hoặc video."
        }
    }
    LaunchedEffect(uid, signedIn) {
        if (signedIn && uid.isNotBlank()) db.collection("userProfiles").document(uid).get()
            .addOnSuccessListener { profile -> authorName = profile.getString("username")?.takeIf { it.isNotBlank() } ?: authorName }
    }
    DisposableEffect(signedIn) {
        if (!signedIn) { posts = emptyList(); loading = false; onDispose { } }
        else {
            loading = true
            val registration = db.collection("posts").whereEqualTo("visibility", "public")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING).limit(50)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) { feedError = "Không tải được bảng tin: ${error.message ?: "lỗi Firestore"}"; loading = false }
                    else {
                        posts = snapshot?.documents.orEmpty().mapNotNull { doc ->
                            val owner = doc.getString("authorUid") ?: return@mapNotNull null
                            SocialPost(doc.id, owner, doc.getString("authorName").orEmpty(), doc.getString("text").orEmpty(),
                                doc.getString("mediaUrl").orEmpty(), doc.getString("mediaType") ?: "none", doc.getTimestamp("createdAt"))
                        }
                        feedError = ""; loading = false
                    }
                }
            onDispose { registration.remove() }
        }
    }
    fun publishPost() {
        if (!signedIn || uploading) return
        val body = draft.trim(); val uri = selectedUri
        if (body.isBlank() && uri == null) { uploadStatus = "Viết nội dung hoặc chọn ảnh/video trước khi đăng."; return }
        uploading = true; uploadStatus = if (uri != null) "Đang tải media lên..." else "Đang đăng bài..."
        scope.launch {
            try {
                var mediaUrl = ""; var mediaType = "none"
                if (uri != null) { val uploaded = uploadSocialMediaToCloudinary(context, uri); mediaUrl = uploaded.first; mediaType = uploaded.second }
                db.collection("posts").add(mapOf(
                    "authorUid" to uid, "authorName" to authorName, "text" to body,
                    "mediaUrl" to mediaUrl, "mediaType" to mediaType, "visibility" to "public",
                    "createdAt" to FieldValue.serverTimestamp()
                )).addOnSuccessListener {
                    draft = ""; selectedUri = null; selectedType = ""; uploadStatus = "Đã đăng bài!"; uploading = false
                }.addOnFailureListener { error ->
                    uploadStatus = "Không lưu được bài viết: ${error.message ?: "lỗi Firestore"}"; uploading = false
                }
            } catch (error: Exception) { uploadStatus = error.message ?: "Không thể đăng bài."; uploading = false }
        }
    }
    val videoPosts = remember(posts) { posts.filter { it.mediaType == "video" && it.mediaUrl.isNotBlank() }.shuffled() }
    LazyColumn(Modifier.fillMaxSize().background(PageBg).padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(top = 14.dp, bottom = 20.dp)) {
        item {
            Column {
                Text("BẢNG TIN CỘNG ĐỒNG", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Text("Khoảnh khắc game thủ", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                Text("Chia sẻ điều đang diễn ra trong thế giới game của bạn.", color = Muted, fontSize = 12.sp)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().height(205.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.width(132.dp).fillMaxHeight().clip(RoundedCornerShape(22.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF17283A), Color(0xFF05080E))))
                        .clickable { if (signedIn) mediaPicker.launch("image/*") else onLogin() }.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(Icons.Default.AccountCircle, null, tint = Color(0xFFEAF2F8), modifier = Modifier.size(58.dp))
                    Box(Modifier.size(52.dp).background(Blue, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, "Tạo tin", tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                    Text("Tạo tin", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                if (videoPosts.isEmpty()) {
                    repeat(2) {
                        Box(Modifier.width(132.dp).fillMaxHeight().clip(RoundedCornerShape(22.dp)).background(Panel), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.PlayCircle, null, tint = Muted, modifier = Modifier.size(36.dp))
                                Text("Video", color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    videoPosts.take(8).forEachIndexed { index, video ->
                        Column(
                            Modifier.width(132.dp).fillMaxHeight().clip(RoundedCornerShape(22.dp))
                                .background(Panel).clickable { selectedVideoIndex = index; showVideoSwipe = true }.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.PlayCircleFilled, null, tint = Color.White, modifier = Modifier.size(48.dp))
                            }
                            Text(video.authorName.ifBlank { "Game thủ" }, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        item { Text("Video", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold) }
        item {
            if (!signedIn) {
                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(16.dp)) {
                    Text("Đăng nhập để tham gia cộng đồng", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Đăng nhập để xem và chia sẻ bài viết công khai.", color = Muted, fontSize = 12.sp)
                    Button(onClick = onLogin, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Đăng nhập / Đăng ký") }
                }
            } else {
                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp))
                    .border(1.dp, Color(0xFF1D4660), RoundedCornerShape(18.dp)).padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountCircle, null, tint = Cyan, modifier = Modifier.size(32.dp)); Spacer(Modifier.width(8.dp))
                        Column { Text(authorName.ifBlank { "Game thủ" }, color = Color.White, fontWeight = FontWeight.Bold); Text("Đang đăng công khai", color = Muted, fontSize = 10.sp) }
                    }
                    OutlinedTextField(value = draft, onValueChange = { draft = it.take(2000) }, modifier = Modifier.fillMaxWidth(),
                        minLines = 2, maxLines = 5, placeholder = { Text("Bạn đang chơi game gì? Chia sẻ khoảnh khắc của bạn...") },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Cyan, unfocusedBorderColor = Color(0xFF31546D),
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                    if (selectedUri != null) Row(Modifier.fillMaxWidth().background(Color(0xFF0A1B2D), RoundedCornerShape(10.dp)).padding(9.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (selectedType == "video") Icons.Default.Videocam else Icons.Default.Image, null, tint = Cyan)
                        Spacer(Modifier.width(8.dp)); Text(if (selectedType == "video") "Đã chọn video" else "Đã chọn ảnh", color = Color.White, modifier = Modifier.weight(1f))
                        IconButton(onClick = { selectedUri = null; selectedType = "" }) { Icon(Icons.Default.Close, "Bỏ media", tint = Muted) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { mediaPicker.launch("*/*") }, enabled = !uploading) {
                            Icon(Icons.Default.AddPhotoAlternate, null); Spacer(Modifier.width(5.dp)); Text("Ảnh / Video")
                        }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { publishPost() }, enabled = !uploading && (draft.isNotBlank() || selectedUri != null)) {
                            if (uploading) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White); Spacer(Modifier.width(7.dp)) }
                            Text(if (uploading) "Đang đăng" else "Đăng bài")
                        }
                    }
                    if (uploadStatus.isNotBlank()) Text(uploadStatus, color = if (uploadStatus.startsWith("Không")) Color(0xFFFF8A80) else Cyan, fontSize = 11.sp)
                    Text("Ảnh tối đa 10 MB · Video tối đa 50 MB", color = Muted, fontSize = 10.sp)
                }
            }
        }
        if (feedError.isNotBlank()) item { Text(feedError, color = Color(0xFFFF8A80), fontSize = 12.sp) }
        if (loading) item { Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Cyan) } }
        else if (posts.isEmpty()) item {
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.DynamicFeed, null, tint = Muted, modifier = Modifier.size(42.dp)); Spacer(Modifier.height(8.dp))
                Text("Bảng tin còn yên ắng", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Hãy đăng bài đầu tiên để mở màn cộng đồng Omlet Reborn!", color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
        } else items(posts.size) { index -> FeedPostCard(post = posts[index], currentUid = uid, currentUserName = authorName, db = db) }
    }
    if (showCreateChooser) {
        Dialog(onDismissRequest = { showCreateChooser = false }) {
            Column(
                Modifier.fillMaxWidth().background(Color(0xFF0B1D34), RoundedCornerShape(26.dp))
                    .border(1.dp, Color(0xFF183D60), RoundedCornerShape(26.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF102946))
                    .clickable { showCreateChooser = false; if (signedIn) mediaPicker.launch("video/*") else onLogin() }
                    .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VideoLibrary, null, tint = Color.White, modifier = Modifier.size(54.dp))
                    Spacer(Modifier.width(14.dp))
                    Text("Đăng video", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF102946))
                    .clickable { showCreateChooser = false }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.MenuBook, null, tint = Color.White, modifier = Modifier.size(54.dp))
                    Spacer(Modifier.width(14.dp))
                    Text("Đăng bài viết", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
    if (showVideoSwipe && videoPosts.isNotEmpty()) {
        Dialog(onDismissRequest = { showVideoSwipe = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            var activeIndex by remember { mutableIntStateOf(selectedVideoIndex.coerceIn(videoPosts.indices)) }
            var dragDistance by remember { mutableFloatStateOf(0f) }
            val currentVideo = videoPosts[activeIndex]
            Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(activeIndex, videoPosts.size) {
                androidx.compose.foundation.gestures.detectVerticalDragGestures(
                    onVerticalDrag = { _, amount -> dragDistance += amount },
                    onDragEnd = {
                        if (dragDistance < -55f) activeIndex = (activeIndex + 1).coerceAtMost(videoPosts.lastIndex)
                        if (dragDistance > 55f) activeIndex = (activeIndex - 1).coerceAtLeast(0)
                        dragDistance = 0f
                    }
                )
            }) {
                androidx.compose.ui.viewinterop.AndroidView(factory = { ctx ->
                    android.widget.VideoView(ctx).apply {
                        setVideoURI(Uri.parse(currentVideo.mediaUrl))
                        setOnPreparedListener { player -> player.isLooping = true; start() }
                    }
                }, update = { view ->
                    if (view.tag != currentVideo.id) {
                        view.tag = currentVideo.id
                        view.setVideoURI(Uri.parse(currentVideo.mediaUrl))
                        view.setOnPreparedListener { player -> player.isLooping = true; view.start() }
                    }
                }, modifier = Modifier.fillMaxSize())
                IconButton(onClick = { showVideoSwipe = false }, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                    Icon(Icons.Default.Close, "Đóng video", tint = Color.White)
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))).padding(20.dp)) {
                    Text(currentVideo.authorName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(currentVideo.text, color = Color.White, fontSize = 14.sp, maxLines = 3)
                    Text("Vuốt lên để xem video tiếp theo", color = Color.LightGray, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun FeedPostCard(post: SocialPost, currentUid: String, currentUserName: String, db: FirebaseFirestore) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val isDev = currentUid == OMLET_DEV_UID
    var showPostMenu by remember(post.id) { mutableStateOf(false) }
    var liked by remember(post.id, currentUid) { mutableStateOf(false) }
    var likeCount by remember(post.id) { mutableIntStateOf(0) }
    var comments by remember(post.id) { mutableStateOf<List<com.google.firebase.firestore.DocumentSnapshot>>(emptyList()) }
    var commentCount by remember(post.id) { mutableIntStateOf(0) }
    var showComments by remember(post.id) { mutableStateOf(false) }
    var commentDraft by remember(post.id) { mutableStateOf("") }
    var replyTarget by remember(post.id) { mutableStateOf<com.google.firebase.firestore.DocumentSnapshot?>(null) }
    DisposableEffect(post.id, currentUid) {
        val likesReg = db.collection("posts").document(post.id).collection("likes").addSnapshotListener { snapshot, _ ->
            likeCount = snapshot?.size() ?: 0; liked = snapshot?.documents?.any { it.id == currentUid } == true
        }
        val commentsReg = db.collection("posts").document(post.id).collection("comments")
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.ASCENDING).limit(100)
            .addSnapshotListener { snapshot, _ -> comments = snapshot?.documents.orEmpty(); commentCount = snapshot?.size() ?: 0 }
        onDispose { likesReg.remove(); commentsReg.remove() }
    }
    val postRef = db.collection("posts").document(post.id)
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp))
        .border(1.dp, Color(0xFF1A3C55), RoundedCornerShape(17.dp)).padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).background(Color(0xFF123B52), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Default.Person, null, tint = Cyan) }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                NameWithDevBadge(post.authorName, post.authorUid, nameSize = 13.sp)
                Text(post.createdAt?.toDate()?.let { java.text.SimpleDateFormat("dd/MM/yyyy · HH:mm", Locale.getDefault()).format(it) } ?: "Vừa đăng", color = Muted, fontSize = 10.sp)
            }
            if (post.authorUid == currentUid || isDev) {
                Box {
                    IconButton(onClick = { showPostMenu = true }) { Icon(Icons.Default.MoreVert, "Tùy chỉnh bài đăng", tint = Muted) }
                    DropdownMenu(expanded = showPostMenu, onDismissRequest = { showPostMenu = false }) {
                        DropdownMenuItem(text = { Text("Chia sẻ") }, leadingIcon = { Icon(Icons.Default.Share, null) }, onClick = {
                            showPostMenu = false
                            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, post.text + " | Mã bài: " + post.id) }
                            context.startActivity(Intent.createChooser(send, "Chia sẻ bài đăng"))
                        })
                        if (isDev) DropdownMenuItem(text = { Text("Ghim bài đăng") }, leadingIcon = { Icon(Icons.Default.PushPin, null) }, onClick = {
                            showPostMenu = false
                            db.collection("posts").document(post.id).update(mapOf("isPinned" to true, "pinnedAt" to FieldValue.serverTimestamp(), "pinnedBy" to currentUid))
                        })
                        DropdownMenuItem(text = { Text("Xóa bài đăng", color = Color(0xFFFF7070)) }, leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF7070)) }, onClick = {
                            showPostMenu = false
                            db.collection("posts").document(post.id).delete()
                        })
                    }
                }
            } else Icon(Icons.Default.Public, null, tint = Muted, modifier = Modifier.size(17.dp))
        }
        if (post.text.isNotBlank()) Text(post.text, color = Color(0xFFEAF2F8), fontSize = 14.sp, lineHeight = 20.sp)
        if (post.mediaUrl.isNotBlank() && post.mediaType == "image") AsyncImage(model = post.mediaUrl, contentDescription = "Ảnh bài viết",
            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(RoundedCornerShape(12.dp)), contentScale = androidx.compose.ui.layout.ContentScale.FillWidth)
        else if (post.mediaUrl.isNotBlank() && post.mediaType == "video") {
            androidx.compose.ui.viewinterop.AndroidView(factory = { ctx ->
                android.widget.VideoView(ctx).apply {
                    setVideoURI(Uri.parse(post.mediaUrl))
                    setMediaController(android.widget.MediaController(ctx).also { it.setAnchorView(this) })
                }
            }, modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp)))
        }
        Divider(color = Color(0xFF24425A))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                val likeRef = postRef.collection("likes").document(currentUid)
                if (liked) likeRef.delete() else likeRef.set(mapOf("uid" to currentUid, "createdAt" to FieldValue.serverTimestamp()))
            }, enabled = currentUid.isNotBlank()) {
                Icon(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, tint = if (liked) Color(0xFFFF6B81) else Muted)
                Spacer(Modifier.width(5.dp)); Text("Thích · $likeCount", color = if (liked) Color(0xFFFF8CA0) else Muted)
            }
            TextButton(onClick = { showComments = !showComments }) {
                Icon(Icons.Default.ChatBubbleOutline, null, tint = Muted); Spacer(Modifier.width(5.dp)); Text("Bình luận · $commentCount", color = Muted)
            }
        }
        if (showComments) {
            Divider(color = Color(0xFF24425A))
            comments.forEach { comment ->
                val parentId = comment.getString("parentCommentId").orEmpty()
                Column(Modifier.fillMaxWidth().padding(start = if (parentId.isBlank()) 0.dp else 18.dp, top = 3.dp, bottom = 3.dp)
                    .background(Color(0xFF0A1B2D), RoundedCornerShape(10.dp)).padding(9.dp)) {
                    if (parentId.isNotBlank()) Text("↳ Trả lời ${comment.getString("parentAuthorName").orEmpty()}", color = Cyan, fontSize = 10.sp)
                    NameWithDevBadge(comment.getString("authorName").orEmpty(), comment.getString("authorUid").orEmpty(), nameSize = 11.sp)
                    Text(comment.getString("text").orEmpty(), color = Color(0xFFD6E3EF), fontSize = 12.sp)
                    TextButton(onClick = { replyTarget = comment }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) { Text("Trả lời", color = Cyan, fontSize = 10.sp) }
                }
            }
            if (replyTarget != null) Text("Đang trả lời ${replyTarget?.getString("authorName").orEmpty()}", color = Cyan, fontSize = 10.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = commentDraft, onValueChange = { commentDraft = it.take(500) }, modifier = Modifier.weight(1f), singleLine = true,
                    placeholder = { Text(if (replyTarget == null) "Viết bình luận..." else "Viết câu trả lời...") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Cyan, unfocusedBorderColor = Color(0xFF31546D),
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                IconButton(enabled = commentDraft.isNotBlank() && currentUid.isNotBlank(), onClick = {
                    val parent = replyTarget
                    postRef.collection("comments").add(mapOf(
                        "authorUid" to currentUid,
                        "authorName" to currentUserName.ifBlank { "Game thủ" },
                        "text" to commentDraft.trim(), "parentCommentId" to (parent?.id ?: ""),
                        "parentAuthorName" to (parent?.getString("authorName") ?: ""),
                        "createdAt" to FieldValue.serverTimestamp()
                    )).addOnSuccessListener { commentDraft = ""; replyTarget = null }
                }) { Icon(Icons.Default.Send, null, tint = Cyan) }
            }
        }
    }
}

private data class ChatFriend(val uid: String, val username: String)

@Composable
private fun ChatPage(signedIn: Boolean, onLogin: () -> Unit, onConversationOpenChange: (Boolean) -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val me = FirebaseAuth.getInstance().currentUser
    val uid = me?.uid.orEmpty()
    val myName = me?.email?.substringBefore("@").orEmpty()
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<ChatFriend>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf("") }
    var searchSequence by remember { mutableStateOf(0) }
    val searchPrefix = remember(query) { normalizeUsernameForSearch(query) }
    var friends by remember { mutableStateOf<List<ChatFriend>>(emptyList()) }
    var friendPresence by remember { mutableStateOf<Map<String, Pair<Boolean, Long>>>(emptyMap()) }
    var friendOnline by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var requests by remember { mutableStateOf<List<ChatFriend>>(emptyList()) }
    var selected by remember { mutableStateOf<ChatFriend?>(null) }
    var viewingProfile by remember { mutableStateOf<ChatFriend?>(null) }
    var viewedProfileData by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var friendProfiles by remember { mutableStateOf<Map<String, Map<String, String>>>(emptyMap()) }
    var isFollowing by remember { mutableStateOf(false) }
    var followingCount by remember { mutableStateOf(0) }
    var followersCount by remember { mutableStateOf(0) }
    var followBusy by remember { mutableStateOf(false) }
    LaunchedEffect(selected?.uid) { onConversationOpenChange(selected != null) }
    DisposableEffect(Unit) { onDispose { onConversationOpenChange(false) } }
    androidx.activity.compose.BackHandler(enabled = selected != null) {
        selected = null
        onConversationOpenChange(false)
    }
    // Ưu tiên đóng trang cá nhân trước khi đóng hội thoại khi bấm back hệ thống.
    androidx.activity.compose.BackHandler(enabled = viewingProfile != null) {
        viewingProfile = null
    }
    var messages by remember { mutableStateOf<List<com.google.firebase.firestore.DocumentSnapshot>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var messageRequestAccepted by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Ghi metadata người gửi/người nhận ngay khi tạo hội thoại mới để chỉ người nhận
    // nhìn thấy yêu cầu nhắn tin. Không ghi đè hướng yêu cầu ở các tin nhắn tiếp theo.
    // Không đọc conversation trước khi ghi: get() trên document chưa tồn tại
    // có thể bị Rules từ chối. set(merge) tạo hội thoại mới hoặc cập nhật metadata.
    // Chỉ ghi requestFromUid/requestToUid khi yêu cầu còn pending; sau khi chấp nhận
    // không ghi đè chiều yêu cầu ban đầu.
    fun prepareConversation(
        conversation: com.google.firebase.firestore.DocumentReference,
        target: ChatFriend
    ): com.google.android.gms.tasks.Task<Void> {
        val data = mutableMapOf<String, Any>(
            "memberUids" to listOf(uid, target.uid).sorted(),
            "memberNames" to mapOf(uid to myName, target.uid to target.username)
        )
        if (!messageRequestAccepted && friends.none { it.uid == target.uid }) {
            data["requestFromUid"] = uid
            data["requestToUid"] = target.uid
            data["requestStatus"] = "pending"
        }
        return conversation.set(data, com.google.firebase.firestore.SetOptions.merge())
    }
    var uploadingChatImage by remember { mutableStateOf(false) }
    var messageLimitReached by remember { mutableStateOf(false) }
    var pendingMessageRequests by remember { mutableStateOf<List<ChatFriend>>(emptyList()) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && selected != null) {
            val target = selected!!
            if (messageLimitReached) {
                info = "Bạn đã gửi đủ 3 tin nhắn cho người chưa kết bạn. Hãy kết bạn để nhắn tin tiếp."
                return@rememberLauncherForActivityResult
            }
            val cid = listOf(uid, target.uid).sorted().joinToString("_")
            uploadingChatImage = true
            scope.launch {
                try {
                    val imageUrl = uploadImageToCloudinary(context, uri)
                    val conversation = db.collection("conversations").document(cid)
                    val memberIds = listOf(uid, target.uid).sorted()
                    prepareConversation(conversation, target).continueWithTask {
                        conversation.collection("messages").add(mapOf(
                            "senderUid" to uid, "senderName" to myName, "text" to "",
                            "imageUrl" to imageUrl, "createdAt" to FieldValue.serverTimestamp()
                        ))
                    }.addOnSuccessListener {
                        info = "Đã gửi ảnh."
                        uploadingChatImage = false
                    }.addOnFailureListener { error ->
                        info = "Ảnh đã tải lên nhưng không gửi được: ${error.message ?: "lỗi không rõ"}"
                        uploadingChatImage = false
                    }
                } catch (error: Exception) {
                    info = error.message ?: "Không tải được ảnh lên Cloudinary."
                    uploadingChatImage = false
                }
            }
        }
    }

    DisposableEffect(uid) {
        if (!signedIn || uid.isBlank()) { onDispose { } }
        else {
            val a = db.collection("users").document(uid).collection("friends")
                .addSnapshotListener { snap, error ->
                    if(error!=null) {
                        info="Lỗi tải bạn bè: ${error.message ?: error.javaClass.simpleName}"
                    } else {
                        friends = snap?.documents?.mapNotNull { doc ->
                            val other = doc.getString("friendUid") ?: doc.id
                            if(other.isBlank()) null else ChatFriend(other, doc.getString("username") ?: "Người chơi")
                        } ?: emptyList()
                    }
                }
            val b = db.collection("friendRequests").document(uid).collection("incoming").addSnapshotListener { snap, error ->
                if(error!=null) info="Lỗi tải lời mời: ${error.message ?: error.javaClass.simpleName}"
                requests = snap?.documents?.map { ChatFriend(it.id, it.getString("senderName") ?: "Người chơi") } ?: emptyList()
            }
            onDispose { a.remove(); b.remove() }
        }
    }

    // Chỉ người NHẬN tin nhắn đầu tiên mới thấy yêu cầu nhắn tin và được phép chấp nhận.
    // Với hội thoại cũ chưa có metadata, xác định người gửi bằng tin nhắn đầu tiên.
    DisposableEffect(uid, friends) {
        if (!signedIn || uid.isBlank()) { onDispose { } }
        else {
            val reg = db.collection("conversations")
                .whereArrayContains("memberUids", uid)
                .addSnapshotListener { snap, _ ->
                    val pending = java.util.concurrent.ConcurrentHashMap<String, ChatFriend>()
                    val docs = snap?.documents.orEmpty().filter { doc ->
                        val members = doc.get("memberUids") as? List<*> ?: emptyList<Any>()
                        val otherUid = members.firstOrNull { it != uid } as? String
                        otherUid != null && otherUid.isNotBlank() && !friends.any { it.uid == otherUid }
                            && doc.getString("requestStatus") != "accepted"
                    }
                    if (docs.isEmpty()) {
                        pendingMessageRequests = emptyList()
                    } else {
                        docs.forEach { doc ->
                            val members = doc.get("memberUids") as? List<*> ?: emptyList<Any>()
                            val otherUid = members.firstOrNull { it != uid } as? String ?: return@forEach
                            val name = (doc.get("memberNames") as? Map<*, *>)?.get(otherUid) as? String
                                ?: "Người chơi"
                            val senderUid = doc.getString("requestFromUid")
                            val recipientUid = doc.getString("requestToUid")
                            if (!senderUid.isNullOrBlank() && !recipientUid.isNullOrBlank()) {
                                if (recipientUid == uid && senderUid == otherUid) {
                                    pending[otherUid] = ChatFriend(otherUid, name)
                                }
                            } else {
                                doc.reference.collection("messages").orderBy("createdAt")
                                    .limit(1).get()
                                    .addOnSuccessListener { first ->
                                        val firstSender = first.documents.firstOrNull()?.getString("senderUid")
                                        if (firstSender == otherUid) {
                                            pending[otherUid] = ChatFriend(otherUid, name)
                                        } else {
                                            pending.remove(otherUid)
                                        }
                                        pendingMessageRequests = pending.values.toList()
                                    }
                            }
                        }
                    }
                }
            onDispose { reg.remove() }
        }
    }

    LaunchedEffect(searchPrefix, uid, signedIn) {
        val requestId = searchSequence + 1
        searchSequence = requestId
        searchResults = emptyList()
        searchError = ""
        if (!signedIn || uid.isBlank() || searchPrefix.length < 2) {
            searching = false
            return@LaunchedEffect
        }
        delay(250)
        searching = true
        db.collection("userDirectory")
            .orderBy("usernameSearch")
            .startAt(searchPrefix)
            .endAt(searchPrefix + "\uf8ff")
            .limit(20)
            .get()
            .addOnSuccessListener { snapshot ->
                if (requestId == searchSequence) {
                    searchResults = snapshot.documents.mapNotNull { doc ->
                        val otherUid = doc.getString("uid") ?: return@mapNotNull null
                        val name = doc.getString("username") ?: return@mapNotNull null
                        if (otherUid == uid) null else ChatFriend(otherUid, name)
                    }.distinctBy { it.uid }
                    searching = false
                }
            }
            .addOnFailureListener { error ->
                if (requestId == searchSequence) {
                    searching = false
                    searchError = "Lỗi tìm kiếm: " + (error.message ?: error.javaClass.simpleName)
                }
            }
    }

    // Tải avatar cho kết quả tìm kiếm (kể cả người chưa là bạn bè).
    LaunchedEffect(searchResults) {
        val missing = searchResults.map { it.uid }.filter { it !in friendProfiles }
        if (missing.isNotEmpty()) {
            missing.chunked(10).forEach { chunk ->
                db.collection("userProfiles").whereIn("uid", chunk).get()
                    .addOnSuccessListener { snap ->
                        snap.documents.forEach { doc ->
                            val suid = doc.id
                            friendProfiles = friendProfiles + (suid to mapOf(
                                "username" to (doc.getString("username") ?: ""),
                                "avatarUrl" to doc.getString("avatarUrl").orEmpty(),
                                "bio" to doc.getString("bio").orEmpty()
                            ))
                        }
                    }
            }
        }
    }

    DisposableEffect(friends) {
        val registrations = friends.flatMap { friend ->
            listOf(
                db.collection("userPresence").document(friend.uid).addSnapshotListener { snapshot, _ ->
                    val lastSeen = snapshot?.getTimestamp("lastSeen")?.toDate()?.time ?: 0L
                    friendPresence = friendPresence + (friend.uid to ((snapshot?.getBoolean("online") == true) to lastSeen))
                },
                db.collection("userProfiles").document(friend.uid).addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && snapshot.exists()) {
                        friendProfiles = friendProfiles + (friend.uid to mapOf(
                            "username" to (snapshot.getString("username") ?: friend.username),
                            "avatarUrl" to snapshot.getString("avatarUrl").orEmpty(),
                            "bio" to snapshot.getString("bio").orEmpty()
                        ))
                    }
                }
            )
        }
        onDispose { registrations.forEach { it.remove() } }
    }

    DisposableEffect(viewingProfile?.uid) {
        val target = viewingProfile
        if (target == null) {
            viewedProfileData = emptyMap()
            isFollowing = false
            followingCount = 0
            followersCount = 0
            onDispose { }
        } else {
            val regs = mutableListOf<com.google.firebase.firestore.ListenerRegistration>()
            regs.add(db.collection("userProfiles").document(target.uid)
                .addSnapshotListener { snapshot, error ->
                    if (error == null && snapshot != null && snapshot.exists()) {
                        viewedProfileData = mapOf(
                            "username" to (snapshot.getString("username") ?: target.username),
                            "avatarUrl" to snapshot.getString("avatarUrl").orEmpty(),
                            "bio" to snapshot.getString("bio").orEmpty()
                        )
                    }
                })
            regs.add(db.collection("users").document(target.uid).collection("followers")
                .addSnapshotListener { snap, _ -> followersCount = snap?.size() ?: 0 })
            regs.add(db.collection("users").document(target.uid).collection("following")
                .addSnapshotListener { snap, _ -> followingCount = snap?.size() ?: 0 })
            if (uid.isNotBlank()) {
                regs.add(db.collection("users").document(uid).collection("following").document(target.uid)
                    .addSnapshotListener { snap, error ->
                        if (error != null) {
                            info = "Không tải được trạng thái follow: ${error.message ?: error.javaClass.simpleName}"
                        } else {
                            isFollowing = snap?.exists() == true
                        }
                    })
            }
            onDispose { regs.forEach { it.remove() } }
        }
    }

    fun toggleFollow(target: ChatFriend) {
        if (!signedIn || uid.isBlank() || followBusy || target.uid == uid) return
        followBusy = true
        val myFollowRef = db.collection("users").document(uid).collection("following").document(target.uid)
        val theirFollowerRef = db.collection("users").document(target.uid).collection("followers").document(uid)

        // Read the canonical following edge on the server before deciding whether
        // to follow or unfollow. The paired follower edge is repaired in the same
        // transaction, even if an earlier partial/legacy state left it inconsistent.
        db.runTransaction { transaction ->
            val currentFollowing = transaction.get(myFollowRef).exists()
            transaction.get(theirFollowerRef)
            if (currentFollowing) {
                transaction.delete(myFollowRef)
                transaction.delete(theirFollowerRef)
            } else {
                transaction.set(myFollowRef, mapOf(
                    "targetUid" to target.uid,
                    "targetUsername" to target.username,
                    "createdAt" to FieldValue.serverTimestamp()
                ))
                transaction.set(theirFollowerRef, mapOf(
                    "followerUid" to uid,
                    "followerUsername" to myName,
                    "createdAt" to FieldValue.serverTimestamp()
                ))
            }
            !currentFollowing
        }.addOnSuccessListener { nowFollowing ->
            isFollowing = nowFollowing
            followBusy = false
        }.addOnFailureListener { error ->
            info = "Không cập nhật được trạng thái follow: ${error.message ?: error.javaClass.simpleName}"
            followBusy = false
        }
    }

    LaunchedEffect(friends, friendPresence) {
        while (true) {
            val now = System.currentTimeMillis()
            friendOnline = friends.associate { friend ->
                val presence = friendPresence[friend.uid]
                friend.uid to (presence?.first == true && now - (presence?.second ?: 0L) < 90_000L)
            }
            delay(15_000L)
        }
    }

    DisposableEffect(selected?.uid, friends, messageRequestAccepted) {
        val target = selected
        if (target == null) {
            messages = emptyList()
            messageRequestAccepted = false
            messageLimitReached = false
            onDispose { }
        } else {
            val cid = listOf(uid, target.uid).sorted().joinToString("_")
            val conversation = db.collection("conversations").document(cid)
            val conversationReg = conversation.addSnapshotListener { doc, _ ->
                messageRequestAccepted = doc?.getString("requestStatus") == "accepted"
            }
            val messagesReg = conversation.collection("messages").orderBy("createdAt").limit(100)
                .addSnapshotListener { snap, _ ->
                    messages = snap?.documents ?: emptyList()
                    val isFriend = friends.any { it.uid == target.uid }
                    val mySent = snap?.documents?.count { it.getString("senderUid") == uid } ?: 0
                    messageLimitReached = uid != OMLET_DEV_UID && !isFriend && !messageRequestAccepted && mySent >= 3
                }
            onDispose { conversationReg.remove(); messagesReg.remove() }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(PageBg).padding(16.dp)) {
        if (!signedIn) {
            Text("Chat", color=Color.White, fontSize=26.sp, fontWeight=FontWeight.Bold)
            FeatureCard(Icons.Default.Lock, "Đăng nhập để dùng Chat", "Đăng nhập để tìm và kết bạn.", Blue)
            Button(onClick=onLogin, modifier=Modifier.fillMaxWidth()) { Text("Đăng nhập / Đăng ký") }
        } else if (selected == null) {
            Text("Chat", color=Color.White, fontSize=26.sp, fontWeight=FontWeight.ExtraBold)
            Text("Tìm người chơi, kết bạn và nhắn tin riêng.", color=Muted, fontSize=12.sp)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.filter { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '.' || ch == '-' || ch == ' ' }.take(24) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Tìm tên người dùng") },
                placeholder = { Text("Ví dụ: ti") },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = Cyan) },
                shape = RoundedCornerShape(14.dp)
            )
            if (searchPrefix.length < 2 && query.isNotBlank()) {
                Text("Nhập ít nhất 2 ký tự để xem gợi ý.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
            if (searching) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 7.dp), color = Cyan, trackColor = Panel)
            }
            if (searchError.isNotBlank()) Text(searchError, color = Color(0xFFFF8A80), fontSize = 11.sp)
            if (searchResults.isNotEmpty()) {
                Text("GỢI Ý TÀI KHOẢN", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                LazyColumn(Modifier.heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(searchResults.size) { index ->
                        val person = searchResults[index]
                        val alreadyFriend = friends.any { it.uid == person.uid }
                        Row(
                            Modifier.fillMaxWidth()
                                .background(Panel, RoundedCornerShape(13.dp))
                                .border(1.dp, Color(0xFF183A60), RoundedCornerShape(13.dp))
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(38.dp).background(Blue.copy(alpha = .20f), CircleShape)
                                .clip(CircleShape).clickable { viewingProfile = person }, contentAlignment = Alignment.Center) {
                                val avatar = friendProfiles[person.uid]?.get("avatarUrl").orEmpty()
                                if (avatar.isNotBlank()) AsyncImage(
                                    model = avatar, contentDescription = "Ảnh đại diện",
                                    modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                ) else Icon(Icons.Default.Person, null, tint = Cyan)
                            }
                            Spacer(Modifier.width(10.dp))
                            Row(Modifier.weight(1f)) { NameWithDevBadge(person.username, person.uid, nameWeight = FontWeight.SemiBold) }
                            if (alreadyFriend) {
                                Text("Bạn bè", color = Cyan, fontSize = 12.sp)
                            } else {
                                Button(
                                    onClick = {
                                        val requestRef = db.collection("friendRequests").document(person.uid)
                                            .collection("incoming").document(uid)
                                        val notificationRef = db.collection("users").document(person.uid)
                                            .collection("notifications").document()
                                        val requestData = mapOf(
                                            "senderUid" to uid,
                                            "senderName" to myName,
                                            "recipientUid" to person.uid,
                                            "createdAt" to FieldValue.serverTimestamp()
                                        )
                                        val notificationData = mapOf(
                                            "fromUid" to uid,
                                            "type" to "friend_request",
                                            "recipientUid" to person.uid,
                                            "title" to "Lời mời kết bạn mới",
                                            "body" to "$myName đã gửi lời mời kết bạn.",
                                            "read" to false,
                                            "createdAt" to FieldValue.serverTimestamp()
                                        )
                                        db.runBatch { batch ->
                                            batch.set(requestRef, requestData)
                                            batch.set(notificationRef, notificationData)
                                        }.addOnSuccessListener {
                                            info = "Đã gửi lời mời cho " + person.username + "."
                                        }.addOnFailureListener { error ->
                                            info = "Lỗi gửi lời mời: " + (error.message ?: error.javaClass.simpleName)
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(20.dp)
                                ) { Text("Kết bạn", fontSize = 11.sp) }
                            }
                        }
                    }
                }
            } else if (searchPrefix.length >= 2 && !searching && searchError.isBlank()) {
                Text("Không tìm thấy tài khoản bắt đầu bằng " + query + ".", color = Muted, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp))
            }
            if(info.isNotBlank()) Text(info,color=Cyan,fontSize=12.sp,modifier=Modifier.padding(top=6.dp))
            Spacer(Modifier.height(10.dp))
            if(requests.isNotEmpty()) {
                Text("LỜI MỜI KẾT BẠN",color=Cyan,fontWeight=FontWeight.Bold,fontSize=12.sp)
                requests.forEach { person ->
                    Row(Modifier.fillMaxWidth().padding(vertical=3.dp).background(Panel,RoundedCornerShape(10.dp)).padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                        Row(Modifier.weight(1f)) { NameWithDevBadge(person.username, person.uid) }
                        TextButton(onClick={
                            val ids=listOf(uid,person.uid).sorted()
                            val edge=db.collection("friendships").document(ids.joinToString("_"))
                            val request=db.collection("friendRequests").document(uid).collection("incoming").document(person.uid)
                            val friendshipId = ids.joinToString("_")
                            val myFriendRef=db.collection("users").document(uid).collection("friends").document(person.uid)
                            val theirFriendRef=db.collection("users").document(person.uid).collection("friends").document(uid)
                            val acceptedNotice=db.collection("users").document(person.uid).collection("notifications").document()
                            db.runBatch { batch ->
                                batch.set(edge,mapOf("memberUids" to ids,"memberNames" to mapOf(uid to myName,person.uid to person.username),"senderUid" to person.uid,"recipientUid" to uid,"createdAt" to FieldValue.serverTimestamp()))
                                batch.set(myFriendRef,mapOf("friendUid" to person.uid,"username" to person.username,"friendshipId" to friendshipId,"createdAt" to FieldValue.serverTimestamp()))
                                batch.set(theirFriendRef,mapOf("friendUid" to uid,"username" to myName,"friendshipId" to friendshipId,"createdAt" to FieldValue.serverTimestamp()))
                                // Kết bạn = tự động follow hai chiều.
                                batch.set(db.collection("users").document(uid).collection("following").document(person.uid),
                                    mapOf("targetUid" to person.uid,"targetUsername" to person.username,"createdAt" to FieldValue.serverTimestamp()))
                                batch.set(db.collection("users").document(person.uid).collection("followers").document(uid),
                                    mapOf("followerUid" to uid,"followerUsername" to myName,"createdAt" to FieldValue.serverTimestamp()))
                                batch.set(db.collection("users").document(person.uid).collection("following").document(uid),
                                    mapOf("targetUid" to uid,"targetUsername" to myName,"createdAt" to FieldValue.serverTimestamp()))
                                batch.set(db.collection("users").document(uid).collection("followers").document(person.uid),
                                    mapOf("followerUid" to person.uid,"followerUsername" to person.username,"createdAt" to FieldValue.serverTimestamp()))
                                batch.set(acceptedNotice,mapOf(
                                    "fromUid" to uid,
                                    "type" to "friend_accepted",
                                    "friendshipId" to friendshipId,
                                    "title" to "Lời mời kết bạn được chấp nhận",
                                    "body" to "$myName đã chấp nhận lời mời kết bạn.",
                                    "read" to false,
                                    "createdAt" to FieldValue.serverTimestamp()
                                ))
                                batch.delete(request)
                            }.addOnSuccessListener {
                                info="Đã kết bạn với ${person.username}."
                            }.addOnFailureListener { error ->
                                info="Lỗi chấp nhận lời mời: ${error.message ?: error.javaClass.simpleName}"
                            }
                        }) { Text("Chấp nhận") }
                        TextButton(onClick={ db.collection("friendRequests").document(uid).collection("incoming").document(person.uid).delete() }) { Text("Từ chối") }
                    }
                }
            }
            if(pendingMessageRequests.isNotEmpty()) {
                Text("YÊU CẦU NHẮN TIN",color=Color(0xFFFFB74D),fontWeight=FontWeight.Bold,fontSize=12.sp)
                pendingMessageRequests.forEach { person ->
                    Row(Modifier.fillMaxWidth().padding(vertical=3.dp).background(Panel,RoundedCornerShape(10.dp)).padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(person.username,Modifier.weight(1f),color=Color.White)
                        TextButton(onClick={
                            val cid=listOf(uid,person.uid).sorted().joinToString("_")
                            db.runBatch { batch ->
                                // Người đang đăng nhập là người nhận yêu cầu, nên chính họ mới chấp nhận.
                                batch.set(db.collection("conversations").document(cid), mapOf(
                                    "requestStatus" to "accepted",
                                    "requestAcceptedBy" to uid,
                                    "requestAcceptedAt" to FieldValue.serverTimestamp()
                                ), com.google.firebase.firestore.SetOptions.merge())
                                // Khi cho phép, người nhận follow người đã gửi yêu cầu.
                                batch.set(db.collection("users").document(uid).collection("following").document(person.uid),
                                    mapOf("targetUid" to person.uid,"targetUsername" to person.username,"createdAt" to FieldValue.serverTimestamp()))
                                batch.set(db.collection("users").document(person.uid).collection("followers").document(uid),
                                    mapOf("followerUid" to uid,"followerUsername" to myName,"createdAt" to FieldValue.serverTimestamp()))
                            }.addOnSuccessListener {
                                pendingMessageRequests = pendingMessageRequests.filterNot { it.uid == person.uid }
                                info="Đã chấp nhận yêu cầu nhắn tin từ ${person.username}."
                            }.addOnFailureListener { error ->
                                info="Lỗi chấp nhận yêu cầu: ${error.message ?: error.javaClass.simpleName}"
                            }
                        }) { Text("Cho phép") }
                        TextButton(onClick={
                            val cid=listOf(uid,person.uid).sorted().joinToString("_")
                            db.collection("conversations").document(cid).delete()
                                .addOnSuccessListener { info="Đã từ chối hội thoại với ${person.username}." }
                                .addOnFailureListener { error -> info="Lỗi từ chối: ${error.message ?: error.javaClass.simpleName}" }
                        }) { Text("Từ chối") }
                    }
                }
            }
            Text("BẠN BÈ",color=Cyan,fontWeight=FontWeight.Bold,fontSize=12.sp)
            if(friends.isEmpty()) Text("Chưa có bạn bè. Hãy tìm tên người dùng để kết bạn.",color=Muted,fontSize=12.sp)
            LazyColumn(verticalArrangement=Arrangement.spacedBy(7.dp)) {
                items(friends.size) { i ->
                    val person=friends[i]
                    Row(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(12.dp)).padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(CircleShape).background(Blue.copy(alpha=.20f))
                            .clickable { viewingProfile = person }, contentAlignment=Alignment.Center) {
                            val avatar = friendProfiles[person.uid]?.get("avatarUrl").orEmpty()
                            if (avatar.isNotBlank()) AsyncImage(model=avatar,contentDescription="Ảnh đại diện",
                                modifier=Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
                            else Icon(Icons.Default.AccountCircle,null,tint=Cyan)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f).clickable { viewingProfile = person }) {
                            NameWithDevBadge(person.username, person.uid)
                            Text(if(friendOnline[person.uid] == true) "● ĐANG HOẠT ĐỘNG" else "● NGOẠI TUYẾN",
                                color=if(friendOnline[person.uid] == true) Color(0xFF45D483) else Muted,
                                fontSize=9.sp,fontWeight=FontWeight.Bold)
                        }
                        TextButton(onClick={
                            selected=person
                            onConversationOpenChange(true)
                        }) { Text("Chat") }
                    }
                }
            }
        } else {
            val person=selected!!
            Column(
                Modifier.fillMaxSize()
                    .background(Color(0xFF030B16))
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(Color(0xFF071729))
                        .padding(horizontal=12.dp, vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically
                ) {
                    IconButton(onClick={ selected=null; onConversationOpenChange(false) }) {
                        Icon(Icons.Default.ArrowBack, null, tint=Color.White)
                    }
                    Box(
                        Modifier.size(58.dp).clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0xFF19E5E9),Color(0xFF078FD4))))
                            .clickable { viewingProfile = person },
                        contentAlignment=Alignment.Center
                    ) {
                        val avatar = friendProfiles[person.uid]?.get("avatarUrl").orEmpty()
                        if (avatar.isNotBlank()) AsyncImage(model=avatar,contentDescription="Ảnh đại diện",
                            modifier=Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
                        else Icon(Icons.Default.Person, null, tint=Color.White, modifier=Modifier.size(36.dp))
                        Box(
                            Modifier.align(Alignment.BottomEnd).size(15.dp)
                                .background(if(friendOnline[person.uid] == true) Color(0xFF35D36F) else Color(0xFF738092),CircleShape)
                                .border(2.dp,Color(0xFF071729),CircleShape)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(person.username.uppercase(),color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Black,
                            modifier=Modifier.clickable { viewingProfile = person })
                        Text(if(friendOnline[person.uid] == true) "ĐANG HOẠT ĐỘNG" else "ĐANG NGOẠI TUYẾN",
                            color=if(friendOnline[person.uid] == true) Color(0xFF45D483) else Muted,
                            fontSize=9.sp,letterSpacing=1.sp)
                    }
                    IconButton(onClick={ info="Cuộc trò chuyện với ${person.username}" }) {
                        Icon(Icons.Default.Info,null,tint=Color(0xFF43B9FF),modifier=Modifier.size(27.dp))
                    }
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal=15.dp, vertical=16.dp),
                    verticalArrangement=Arrangement.spacedBy(15.dp)
                ) {
                    items(messages.size) { i ->
                        val doc=messages[i]
                        val mine=doc.getString("senderUid")==uid
                        val body=doc.getString("text").orEmpty()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement=if(mine) Arrangement.End else Arrangement.Start,
                            verticalAlignment=Alignment.Bottom) {
                            if (!mine) {
                                Box(Modifier.size(30.dp).clip(CircleShape).background(Panel)
                                    .clickable { viewingProfile = person }, contentAlignment=Alignment.Center) {
                                    val avatar = friendProfiles[person.uid]?.get("avatarUrl").orEmpty()
                                    if (avatar.isNotBlank()) AsyncImage(model=avatar,contentDescription="Mở hồ sơ",
                                        modifier=Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
                                    else Icon(Icons.Default.Person,null,tint=Cyan)
                                }
                                Spacer(Modifier.width(7.dp))
                            }
                            Column(
                                Modifier.widthIn(max=275.dp)
                                    .background(
                                        Brush.linearGradient(
                                            if(mine) listOf(Color(0xFF14E5E9),Color(0xFF078BCB))
                                            else listOf(Color(0xFF10263B),Color(0xFF1B4056))
                                        ),
                                        RoundedCornerShape(
                                            topStart=25.dp,topEnd=25.dp,
                                            bottomStart=if(mine)25.dp else 6.dp,
                                            bottomEnd=if(mine)6.dp else 25.dp
                                        )
                                    )
                                    .border(1.dp,Color.White.copy(alpha=.10f),RoundedCornerShape(25.dp))
                                    .padding(horizontal=19.dp,vertical=13.dp)
                            ) {
                                Text(
                                    if(mine) "BẠN" else (doc.getString("senderName") ?: person.username).uppercase(),
                                    color=Color.White.copy(alpha=.72f),fontSize=9.sp,
                                    modifier=Modifier.padding(bottom=6.dp).then(
                                        if (!mine) Modifier.clickable { viewingProfile = person } else Modifier
                                    )
                                )
                                if (doc.getString("imageUrl") != null) {
                                    AsyncImage(
                                        model = doc.getString("imageUrl"),
                                        contentDescription = "Ảnh được gửi trong chat",
                                        modifier = Modifier.widthIn(max = 235.dp).heightIn(max = 260.dp)
                                    )
                                }
                                if (body.isNotBlank()) Text(body,color=Color.White,fontSize=16.sp,fontWeight=FontWeight.Bold)
                            }
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth()
                        .background(Color(0xFF061525),RoundedCornerShape(bottomStart=22.dp,bottomEnd=22.dp))
                ) {
                    if (uploadingChatImage) {
                        LinearProgressIndicator(
                            Modifier.fillMaxWidth(),
                            color = Cyan,
                            trackColor = Panel
                        )
                        Text("Đang tải ảnh lên...", color = Cyan, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    }
                    if (messageLimitReached) {
                        Text(
                            "Đã gửi đủ 3 tin nhắn. Hãy kết bạn để nhắn tin tiếp.",
                            color = Color(0xFFFFB74D), fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal=9.dp,vertical=10.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ) {
                    IconButton(enabled = !uploadingChatImage, onClick={ imagePicker.launch("image/*") }) {
                        Icon(Icons.Default.Image,null,tint=Color(0xFF18D9E8),modifier=Modifier.size(29.dp))
                    }
                    OutlinedTextField(
                        value=draft,onValueChange={draft=it.take(300)},modifier=Modifier.weight(1f),
                        singleLine=true,placeholder={Text("Nhắn tin...",color=Color(0xFF9CB3C6))},
                        shape=RoundedCornerShape(28.dp),
                        colors=OutlinedTextFieldDefaults.colors(
                            focusedBorderColor=Color(0xFF20E5EC),unfocusedBorderColor=Color(0xFF31546D),
                            focusedTextColor=Color.White,unfocusedTextColor=Color.White,cursorColor=Color(0xFF37E8F1)
                        )
                    )
                    IconButton(
                        enabled=draft.isNotBlank() && !messageLimitReached,
                        onClick={
                            if (messageLimitReached) {
                                info="Bạn đã gửi đủ 3 tin nhắn cho người chưa kết bạn. Hãy kết bạn để nhắn tin tiếp."
                                return@IconButton
                            }
                            val cid=listOf(uid,person.uid).sorted().joinToString("_")
                            val convo=db.collection("conversations").document(cid)
                            val ids=listOf(uid,person.uid).sorted()
                            val textToSend=draft.trim()
                            prepareConversation(convo, person).continueWithTask {
                                convo.collection("messages").add(
                                    mapOf("senderUid" to uid,"senderName" to myName,"text" to textToSend,"createdAt" to FieldValue.serverTimestamp())
                                )
                            }.addOnSuccessListener {
                                db.collection("users").document(person.uid).collection("notifications").document().set(
                                    mapOf(
                                        "fromUid" to uid,"type" to "message","friendshipId" to cid,
                                        "title" to "Tin nhắn mới từ $myName","body" to textToSend.take(100),
                                        "read" to false,"createdAt" to FieldValue.serverTimestamp()
                                    )
                                )
                                draft=""
                            }.addOnFailureListener { error ->
                                info="Không gửi được tin nhắn: " + (error.message ?: error.javaClass.simpleName)
                            }
                        }
                    ) {
                        Icon(Icons.Default.Send,null,tint=Color(0xFF21E6F0),modifier=Modifier.size(29.dp))
                    }
                    IconButton(enabled=!messageLimitReached, onClick={
                        if (messageLimitReached) {
                            info="Bạn đã gửi đủ 3 tin nhắn cho người chưa kết bạn. Hãy kết bạn để nhắn tin tiếp."
                            return@IconButton
                        }
                        val cid=listOf(uid,person.uid).sorted().joinToString("_")
                        val convo=db.collection("conversations").document(cid)
                        prepareConversation(convo, person).continueWithTask {
                            convo.collection("messages").add(mapOf(
                                "senderUid" to uid,"senderName" to myName,"text" to "👍","createdAt" to FieldValue.serverTimestamp()
                            ))
                        }.addOnFailureListener { info="Không gửi được 👍: ${it.message ?: "lỗi không rõ"}" }
                    }) {
                        Icon(Icons.Default.ThumbUp,null,tint=Color(0xFF18D3E7),modifier=Modifier.size(26.dp))
                    }
                    }
                }
            }
        }
        }

        if (viewingProfile != null) {
            val target = viewingProfile!!
            val profileName = viewedProfileData["username"]?.ifBlank { target.username } ?: target.username
            val profileAvatar = viewedProfileData["avatarUrl"].orEmpty()
            val profileBio = viewedProfileData["bio"].orEmpty()
            val myUid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
            val isOwnProfile = myUid == target.uid
            Column(Modifier.fillMaxSize().background(Color(0xFF030B16))) {
                Row(Modifier.fillMaxWidth().background(Color(0xFF071729)).padding(horizontal=10.dp,vertical=8.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    IconButton(onClick={ viewingProfile = null }) {
                        Icon(Icons.Default.ArrowBack,null,tint=Color.White)
                    }
                    Text("Trang cá nhân",color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold)
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(18.dp))
                    Box(Modifier.size(128.dp).clip(CircleShape).background(Panel),contentAlignment=Alignment.Center) {
                        if (profileAvatar.isNotBlank()) AsyncImage(model=profileAvatar,
                            contentDescription="Ảnh đại diện",modifier=Modifier.fillMaxSize(),
                            contentScale=androidx.compose.ui.layout.ContentScale.Crop)
                        else Icon(Icons.Default.Person,null,tint=Cyan,modifier=Modifier.size(84.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    NameWithDevBadge(profileName, target.uid, nameSize=24.sp)
                    Text("@" + normalizeUsernameForSearch(profileName),color=Cyan,fontSize=14.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(if(friendOnline[target.uid] == true) "● ĐANG HOẠT ĐỘNG" else "● NGOẠI TUYẾN",
                        color=if(friendOnline[target.uid] == true) Color(0xFF45D483) else Muted,fontSize=12.sp)
                    Spacer(Modifier.height(20.dp))
                    // 3 cột số liệu: Đã theo dõi / Follower / Thích
                    Row(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(16.dp))
                        .border(1.dp,Color(0xFF183A60),RoundedCornerShape(16.dp)).padding(vertical=14.dp),
                        horizontalArrangement=Arrangement.SpaceEvenly) {
                        Column(horizontalAlignment=Alignment.CenterHorizontally) {
                            Text(followingCount.toString(),color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
                            Text("Đã theo dõi",color=Muted,fontSize=11.sp)
                        }
                        Column(horizontalAlignment=Alignment.CenterHorizontally) {
                            Text(followersCount.toString(),color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
                            Text("Follower",color=Muted,fontSize=11.sp)
                        }
                        Column(horizontalAlignment=Alignment.CenterHorizontally) {
                            Text("0",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
                            Text("Thích",color=Muted,fontSize=11.sp)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    // Nút Follow / Nhắn tin (không hiện nếu là hồ sơ của chính mình)
                    if (!isOwnProfile) {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            Button(onClick={ toggleFollow(target) },enabled=!followBusy,
                                modifier=Modifier.weight(1f),
                                shape=RoundedCornerShape(14.dp),
                                colors=ButtonDefaults.buttonColors(
                                    containerColor=if(isFollowing) Color(0xFF183A60) else Blue)) {
                                Text(if(isFollowing) "Đang follow" else "Follow",
                                    color=Color.White,fontWeight=FontWeight.Bold)
                            }
                            Button(onClick={
                                viewingProfile = null
                                selected = target
                                onConversationOpenChange(true)
                            },modifier=Modifier.weight(1f),
                                shape=RoundedCornerShape(14.dp),
                                colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF183A60))) {
                                Text("Nhắn tin",color=Color.White,fontWeight=FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                    Column(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(16.dp))
                        .border(1.dp,Color(0xFF183A60),RoundedCornerShape(16.dp)).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("TIỂU SỬ",color=Cyan,fontSize=11.sp,fontWeight=FontWeight.Bold)
                        Text(if(profileBio.isBlank()) "Chưa có tiểu sử." else profileBio,
                            color=Color.White,fontSize=14.sp,lineHeight=20.sp)
                    }
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Default.BookmarkBorder,null,tint=Cyan,modifier=Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("ĐÃ GHIM",color=Cyan,fontSize=12.sp,fontWeight=FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(16.dp))
                        .border(1.dp,Color(0xFF183A60),RoundedCornerShape(16.dp)).padding(20.dp),
                        contentAlignment=Alignment.Center) {
                        Text("Chưa có bài đăng nào được ghim.",color=Muted,fontSize=13.sp)
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }
}


@Composable
private fun NotificationsPage(signedIn: Boolean, onLogin: () -> Unit, onOpenChat: () -> Unit) {
    val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    var notifications by remember(uid) { mutableStateOf<List<com.google.firebase.firestore.DocumentSnapshot>>(emptyList()) }
    var loading by remember(uid) { mutableStateOf(true) }
    var error by remember(uid) { mutableStateOf("") }

    DisposableEffect(uid, signedIn) {
        if (!signedIn || uid.isBlank()) {
            loading = false
            onDispose { }
        } else {
            val registration = FirebaseFirestore.getInstance()
                .collection("users").document(uid).collection("notifications")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(60)
                .addSnapshotListener { snap, e ->
                    if (e != null) error = e.message ?: "Không tải được thông báo."
                    else {
                        notifications = snap?.documents.orEmpty()
                        loading = false
                    }
                }
            onDispose { registration.remove() }
        }
    }

    Column(Modifier.fillMaxSize().background(PageBg).padding(16.dp)) {
        Text("Thông báo", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Text("Nhận thông báo về lời mời kết bạn, tin nhắn và thông tin mới nhất trên app.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        if (!signedIn) {
            FeatureCard(Icons.Default.Lock, "Đăng nhập để nhận thông báo", "Lời mời và tin nhắn sẽ được lưu theo tài khoản.", Blue)
            Button(onClick = onLogin, modifier = Modifier.fillMaxWidth()) { Text("Đăng nhập / Đăng ký") }
        } else if (loading) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Cyan)
            }
        } else if (notifications.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.NotificationsNone, null, tint = Muted, modifier = Modifier.size(58.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Chưa có thông báo mới", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Lời mời kết bạn và tin nhắn mới sẽ xuất hiện ở đây.",
                        color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            if (error.isNotBlank()) Text(error, color = Color(0xFFFF8A80), fontSize = 12.sp)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(notifications.size) { index ->
                    val doc = notifications[index]
                    val read = doc.getBoolean("read") == true
                    Row(
                        Modifier.fillMaxWidth()
                            .background(Panel, RoundedCornerShape(14.dp))
                            .border(1.dp, if (read) Color(0xFF18304D) else Cyan.copy(alpha = .55f), RoundedCornerShape(14.dp))
                            .clickable {
                                if (!read) doc.reference.update("read", true)
                                onOpenChat()
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            when (doc.getString("type")) {
                                "friend_request", "friend_accepted" -> Icons.Default.GroupAdd
                                "message" -> Icons.Default.ChatBubble
                                else -> Icons.Default.Notifications
                            },
                            null, tint = if (read) Muted else Cyan, modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(doc.getString("title") ?: "Thông báo Omlet", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(doc.getString("body") ?: "", color = Muted, fontSize = 12.sp)
                            Text(if (read) "Đã xem" else "Mới", color = if (read) Muted else Cyan, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun FeatureCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String, tint: Color) {
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(17.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp).background(tint.copy(alpha = .18f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(detail, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

private data class GameRoom(
    val id: String,
    val name: String,
    val game: String,
    val description: String,
    val version: String,
    val hostUid: String,
    val hostEmail: String,
    val maxPlayers: Long,
    val members: List<String>
)

private object MinecraftVersions {
    val all = listOf(
        "1.12.0", "1.12.1", "1.13.0", "1.13.1",
        "1.14.0", "1.14.1", "1.15.0", "1.15.1",
        "1.16.0", "1.16.1", "1.16.2", "1.16.3", "1.16.4", "1.16.5", "1.16.10", "1.16.20", "1.16.40", "1.16.100", "1.16.200", "1.16.201", "1.16.210", "1.16.220", "1.16.221",
        "1.17.0", "1.17.1", "1.17.2", "1.17.10", "1.17.11", "1.17.30", "1.17.32", "1.17.40", "1.17.41",
        "1.18.0", "1.18.1", "1.18.2", "1.18.10", "1.18.11", "1.18.12", "1.18.30", "1.18.31", "1.18.32",
        "1.19.0", "1.19.1", "1.19.2", "1.19.10", "1.19.11", "1.19.20", "1.19.21", "1.19.30", "1.19.31", "1.19.40", "1.19.41", "1.19.50", "1.19.51", "1.19.60", "1.19.62", "1.19.70", "1.19.71", "1.19.80", "1.19.81", "1.19.83",
        "1.20.0", "1.20.1", "1.20.10", "1.20.12", "1.20.15", "1.20.30", "1.20.32", "1.20.40", "1.20.41", "1.20.50", "1.20.51", "1.20.60", "1.20.62", "1.20.70", "1.20.71", "1.20.80", "1.20.81",
        "1.21.0", "1.21.1", "1.21.2", "1.21.20", "1.21.21", "1.21.30", "1.21.31", "1.21.40", "1.21.41", "1.21.50", "1.21.51", "1.21.60", "1.21.62", "1.21.70", "1.21.72", "1.21.80", "1.21.81", "1.21.90", "1.21.93", "1.21.100", "1.21.101", "1.21.110", "1.21.111", "1.21.120", "1.21.121", "1.21.124",
        "v26.0", "v26.1", "v26.2", "v26.3", "v26.4",
        "v26.10", "v26.11", "v26.12", "v26.13", "v26.14", "v26.15", "v26.16", "v26.17", "v26.18", "v26.19",
        "v26.20", "v26.21", "v26.22", "v26.23", "v26.30", "v26.40"
    )
}

@Composable
private fun RoomsPage(signedIn: Boolean, userEmail: String, onLogin: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val user = FirebaseAuth.getInstance().currentUser
    var rooms by remember { mutableStateOf<List<GameRoom>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var showCreate by remember { mutableStateOf(false) }
    var roomName by remember { mutableStateOf("") }
    var game by remember { mutableStateOf("Minecraft PE") }
    var description by remember { mutableStateOf("") }
    var maxPlayers by remember { mutableStateOf("8") }
    var minecraftVersion by remember { mutableStateOf(detectMinecraftVersion(context)) }
        var busy by remember { mutableStateOf(false) }
    var pendingRoomId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(signedIn) {
        if (!signedIn) {
            rooms = emptyList()
            loading = false
            onDispose { }
        } else {
            val registration: ListenerRegistration = db.collection("rooms")
                .whereEqualTo("status", "open")
                .addSnapshotListener { snapshot, e ->
                    if (e != null) {
                        error = "Không tải được phòng: ${e.localizedMessage ?: "lỗi kết nối"}"
                        loading = false
                    } else {
                        rooms = snapshot?.documents?.mapNotNull { doc ->
                            val data = doc.data ?: return@mapNotNull null
                            val heartbeat = data["lastHeartbeat"] as? com.google.firebase.Timestamp
                            if (data["isLive"] != true || heartbeat == null || System.currentTimeMillis() - heartbeat.toDate().time > 45000L) return@mapNotNull null
                            GameRoom(
                                doc.id,
                                data["name"] as? String ?: "Phòng chưa đặt tên",
                                data["game"] as? String ?: "Minecraft PE",
                                data["description"] as? String ?: "",
                                data["version"] as? String ?: "Chưa chọn",
                                data["hostUid"] as? String ?: "",
                                data["hostEmail"] as? String ?: "Người chơi",
                                (data["maxPlayers"] as? Number)?.toLong() ?: 8L,
                                (data["members"] as? List<*>)?.filterIsInstance<String>()?.distinct() ?: emptyList()
                            )
                        } ?: emptyList()
                        loading = false
                        error = ""
                    }
                }
            onDispose { registration.remove() }
        }
    }

    Column(Modifier.fillMaxSize().background(PageBg).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Phòng chơi", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                Text("Tạo phòng hoặc tìm đồng đội để chơi cùng.", color = Muted, fontSize = 12.sp)
            }
            Button(
                enabled = pendingRoomId == null,
                onClick = { if (signedIn) { minecraftVersion = detectMinecraftVersion(context); showCreate = true } else onLogin() },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF20B8F5),
                    contentColor = Color(0xFF06172E)
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp, pressedElevation = 2.dp)
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(5.dp))
                Text(if (pendingRoomId == null) "Tạo phòng" else "Đang đồng bộ")
            }
        }
        Spacer(Modifier.height(14.dp))
        if (!signedIn) {
            FeatureCard(Icons.Default.Lock, "Đăng nhập để chơi cùng", "Bạn cần đăng nhập trước khi tạo hoặc tham gia phòng.", Blue)
            Spacer(Modifier.height(10.dp))
            Button(onClick = onLogin, modifier = Modifier.fillMaxWidth()) { Text("Đăng nhập / Đăng ký") }
        } else {
            if (info.isNotBlank()) Text(info, color = Cyan, fontSize = 12.sp)
            if (error.isNotBlank()) Text(error, color = Color(0xFFFF8A80), fontSize = 12.sp)
            if (pendingRoomId != null) Text("Phòng đang chờ đồng bộ với máy chủ. Không tạo phòng mới lúc này; khi kết nối ổn định, thao tác sẽ tự hoàn tất hoặc báo lỗi cụ thể.", color = Color(0xFFFFC76B), fontSize = 12.sp)
            when {
                loading -> CircularProgressIndicator(color = Cyan, modifier = Modifier.align(Alignment.CenterHorizontally))
                rooms.isEmpty() -> Column(
                    Modifier.fillMaxWidth().weight(1f)
                        .padding(top = 18.dp)
                        .background(
                            Brush.verticalGradient(listOf(Color(0xFF08182A), Color(0xFF06243B), Color(0xFF071426))),
                            RoundedCornerShape(22.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    val emptyRoomImage = remember {
                        runCatching {
                            val encoded = context.assets.open("empty_rooms_image.b64").bufferedReader().use { it.readText() }
                            val bytes = Base64.decode(encoded, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
                        }.getOrNull()
                    }
                    if (emptyRoomImage != null) {
                        Image(
                            bitmap = emptyRoomImage,
                            contentDescription = "Minh họa chưa có phòng đang mở",
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit
                        )
                    } else {
                        Box(
                            Modifier.size(190.dp).background(
                                Brush.radialGradient(listOf(Color(0x5534E9F4), Color.Transparent)),
                                CircleShape
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.MeetingRoom, null, tint = Color(0xFF36D8F0), modifier = Modifier.size(108.dp))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Chưa có phòng nào đang mở", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Hãy tạo phòng đầu tiên và mời bạn bè nhé.", color = Muted, fontSize = 12.sp)
                }
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(rooms.size) { index ->
                        val room = rooms[index]
                        val joined = user?.uid?.let { it in room.members } == true
                        Column(
                            Modifier.fillMaxWidth()
                                .background(Panel, RoundedCornerShape(18.dp))
                                .border(1.dp, Color(0xFF193B60), RoundedCornerShape(18.dp))
                                .padding(16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.SportsEsports, null, tint = Cyan)
                                Spacer(Modifier.width(8.dp))
                                Text(room.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                                Text("${room.members.size}/${room.maxPlayers}", color = Cyan, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(room.game + " • " + room.version + " • Chủ phòng: " + room.hostEmail.substringBefore("@"), color = Muted, fontSize = 11.sp)
                            if (room.description.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(room.description, color = Color(0xFFD2E1F3), fontSize = 13.sp)
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Mã: ${room.id.takeLast(6).uppercase()}", color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                if (room.hostUid == user?.uid) {
                                    OutlinedButton(onClick = {
                                        db.collection("rooms").document(room.id).update("status", "closed")
                                            .addOnSuccessListener { info = "Đã đóng phòng." }
                                            .addOnFailureListener { error = it.localizedMessage ?: "Không đóng được phòng." }
                                    }) { Text("Đóng phòng") }
                                } else if (joined) {
                                    OutlinedButton(onClick = {
                                        run {
                                            val uid=user?.uid ?: return@run
                                            val ref=db.collection("rooms").document(room.id)
                                            db.runTransaction { tx ->
                                                val snap=tx.get(ref)
                                                val members=(snap.get("members") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                                                val names=(snap.get("memberNames") as? Map<*,*>)?.entries
                                                    ?.mapNotNull { (k,v) -> if(k is String && v is String) k to v else null }?.toMap()?.toMutableMap() ?: mutableMapOf()
                                                members.forEach { memberUid ->
                                                    names.putIfAbsent(memberUid, if(memberUid==snap.getString("hostUid")) (snap.getString("hostEmail") ?: "Chủ phòng").substringBefore("@") else "Người chơi")
                                                }
                                                names.remove(uid)
                                                tx.update(ref,mapOf(
                                                    "members" to FieldValue.arrayRemove(uid),
                                                    "memberNames" to names
                                                ))
                                            }.addOnSuccessListener { info = "Đã rời phòng." }
                                            .addOnFailureListener { error = it.localizedMessage ?: "Không thể rời phòng." }
                                        }
                                    }) { Text("Rời phòng") }
                                } else {
                                    Button(
                                        enabled = !busy && room.members.size < room.maxPlayers.toInt(),
                                        onClick = {
                                            val uid = user?.uid ?: return@Button
                                            busy = true
                                            val ref = db.collection("rooms").document(room.id)
                                            db.runTransaction { tx ->
                                                val snap = tx.get(ref)
                                                val members = (snap.get("members") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                                                val cap = (snap.getLong("maxPlayers") ?: 8L).toInt()
                                                if (snap.getString("status") != "open") throw IllegalStateException("Phòng đã đóng.")
                                                if (uid !in members && members.size >= cap) throw IllegalStateException("Phòng đã đủ người.")
                                                if (uid !in members) {
                                                    val names=(snap.get("memberNames") as? Map<*,*>)?.entries
                                                        ?.mapNotNull { (k,v) -> if(k is String && v is String) k to v else null }?.toMap()?.toMutableMap() ?: mutableMapOf()
                                                    val hostUid=snap.getString("hostUid")
                                                    val hostName=(snap.getString("hostEmail") ?: "Chủ phòng").substringBefore("@")
                                                    members.forEach { memberUid ->
                                                        names.putIfAbsent(memberUid, if(memberUid==hostUid) hostName else "Người chơi")
                                                    }
                                                    if(!hostUid.isNullOrBlank()) names.putIfAbsent(hostUid,hostName)
                                                    names[uid]=user?.email?.substringBefore("@") ?: "Người chơi"
                                                    tx.update(ref,mapOf(
                                                        "members" to FieldValue.arrayUnion(uid),
                                                        "memberNames" to names
                                                    ))
                                                }
                                            }.addOnSuccessListener { info = "Đã tham gia phòng!" ; busy = false }
                                                .addOnFailureListener { error = it.localizedMessage ?: "Không thể tham gia."; busy = false }
                                        }
                                    ) { Text(if (room.members.size.toLong() >= room.maxPlayers) "Đã đầy" else "Tham gia") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        Dialog(
            onDismissRequest = { if (!busy) showCreate = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                Modifier.fillMaxWidth(.92f).widthIn(max = 460.dp)
                    .border(2.dp, Brush.linearGradient(listOf(Color(0xFF8BFFFF), Color(0xFF19BFFF), Color(0xFF3E72FF), Color(0xFF8BFFFF))), RoundedCornerShape(30.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF174C78), Color(0xFF0C2A4A), Color(0xFF071426))), RoundedCornerShape(30.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).background(Brush.linearGradient(listOf(Color(0xFF25F2F0), Color(0xFF168BFF))), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(27.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Tạo phòng mới", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                        Text("MỞ PHÒNG • MỜI ĐỒNG ĐỘI", color = Color(0xFF67EFFF), fontSize = 9.sp, letterSpacing = 1.2.sp)
                    }
                }
                Spacer(Modifier.height(18.dp))
                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF35F4FF),
                    unfocusedBorderColor = Color(0xFF5D91B8),
                    focusedLabelColor = Color(0xFF7AFAFF),
                    cursorColor = Color(0xFF7AFAFF),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                )
                OutlinedTextField(value = roomName, onValueChange = { roomName = it.take(40) }, label = { Text("Tên phòng") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = fieldColors)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = game, onValueChange = { game = it.take(30) }, label = { Text("Game") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = fieldColors)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = description, onValueChange = { description = it.take(120) }, label = { Text("Mô tả (không bắt buộc)") }, modifier = Modifier.fillMaxWidth(), minLines = 2, shape = RoundedCornerShape(18.dp), colors = fieldColors)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = maxPlayers, onValueChange = { maxPlayers = it.filter(Char::isDigit).take(2) }, label = { Text("Số người tối đa (2–20)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = fieldColors)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { showCreate = false }, modifier = Modifier.weight(1f), enabled = !busy) { Text("Hủy") }
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = !busy && roomName.isNotBlank() && (maxPlayers.toIntOrNull() ?: 0) in 2..20,
                        onClick = {
                            val uid = user?.uid ?: return@Button
                            busy = true
                            val data = hashMapOf(
                                "name" to roomName.trim(),
                                "game" to game.trim().ifBlank { "Minecraft PE" },
                                "description" to description.trim(),
                                "version" to minecraftVersion,
                                "hostUid" to uid,
                                "hostEmail" to (userEmail.ifBlank { "Người chơi" }),
                                "maxPlayers" to (maxPlayers.toLongOrNull() ?: 8L),
                                "members" to listOf(uid),
                                "memberNames" to mapOf(uid to (userEmail.substringBefore("@").ifBlank { "Người chơi" })),
                                "status" to "open",
                                "isLive" to false,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                            val roomRef = db.collection("rooms").document()
                            var completed = false
                            fun finishCreate(success: Boolean, message: String? = null) {
                                if (completed) return
                                completed = true
                                pendingRoomId = null
                                busy = false
                                if (success) {
                                    val roomCode = roomRef.id.takeLast(6).uppercase()
                                    showCreate = false
                                    roomName = ""
                                    description = ""
                                    maxPlayers = "8"
                                    minecraftVersion = detectMinecraftVersion(context)
                                    info = "Tạo phòng thành công! Mã phòng: $roomCode"
                                    android.widget.Toast.makeText(
                                        context, "Tạo phòng thành công! Mã: $roomCode",
                                        android.widget.Toast.LENGTH_LONG
                                    ).show()
                                    val minecraftIntent = context.packageManager
                                        .getLaunchIntentForPackage(ChatBubbleService.MINECRAFT_PACKAGE)
                                    if (minecraftIntent != null) {
                                        minecraftIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        try {
                                            context.startActivity(minecraftIntent)
                                        } catch (_: Exception) {
                                            error = "Phòng đã tạo ($roomCode), nhưng không mở được Minecraft."
                                        }
                                    } else {
                                        error = "Phòng đã tạo ($roomCode) nhưng chưa tìm thấy Minecraft PE."
                                    }
                                } else {
                                    error = message ?: "Tạo phòng chưa thành công. Hãy kiểm tra mạng rồi thử lại."
                                }
                            }

                            roomRef.set(data)
                                .addOnSuccessListener {
                                    finishCreate(true)
                                }
                                .addOnFailureListener { e ->
                                    val firestoreError = e as? com.google.firebase.firestore.FirebaseFirestoreException
                                    val detail = buildString {
                                        append(firestoreError?.code?.name ?: e.javaClass.simpleName)
                                        e.localizedMessage?.takeIf { it.isNotBlank() }?.let { append(": "); append(it) }
                                    }
                                    finishCreate(false, "Không tạo được phòng — $detail")
                                }

                            // Nếu phản hồi ghi bị treo, xác minh trực tiếp trên máy chủ thay vì để nút quay mãi.
                            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                if (!completed) {
                                    roomRef.get(com.google.firebase.firestore.Source.SERVER)
                                        .addOnSuccessListener { saved ->
                                            if (saved.exists() && saved.getString("hostUid") == uid) {
                                                finishCreate(true)
                                            } else if (!completed) {
                                                // Chưa thấy trên máy chủ tại thời điểm kiểm tra không đồng nghĩa lệnh ghi đã thất bại.
                                                // Giữ callback set() hoạt động để nhận kết quả muộn, tránh tạo trùng phòng.
                                                busy = false
                                                pendingRoomId = roomRef.id
                                                info = "Đang chờ máy chủ xác nhận phòng. Không cần bấm tạo lại."
                                            }
                                        }
                                        .addOnFailureListener { checkError ->
                                            if (!completed) {
                                                // Không khóa kết quả của set(): nếu lệnh ghi thành công muộn, callback bên trên vẫn xử lý.
                                                busy = false
                                                pendingRoomId = roomRef.id
                                                val code = (checkError as? com.google.firebase.firestore.FirebaseFirestoreException)?.code?.name
                                                    ?: checkError.javaClass.simpleName
                                                info = "Chưa xác minh được với máy chủ ($code). Phòng có thể đang chờ đồng bộ; đừng tạo lại."
                                            }
                                        }
                                }
                            }, 15000L)
                        }
                    ) { Text(if (busy) "Đang tạo..." else "Tạo") }
                }
            }
        }
    }
}

@Composable
private fun AuthPage(
    email: String, onEmail: (String) -> Unit,
    password: String, onPassword: (String) -> Unit,
    message: String, authReady: Boolean, onMessage: (String) -> Unit,
    onAuthenticated: (String) -> Unit
) {
    var registering by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }

    fun showError(error: Exception?) {
        val code = (error as? com.google.firebase.auth.FirebaseAuthException)?.errorCode.orEmpty()
        onMessage(when {
            code.contains("WEAK_PASSWORD") -> "Mật khẩu cần ít nhất 6 ký tự."
            code.contains("EMAIL_ALREADY_IN_USE") -> "Tên đăng nhập này đã được sử dụng."
            code.contains("INVALID_LOGIN_CREDENTIALS") || code.contains("USER_NOT_FOUND") ->
                "Tên đăng nhập hoặc mật khẩu không chính xác."
            code.contains("NETWORK") -> "Không có kết nối mạng. Hãy thử lại."
            code.contains("OPERATION_NOT_ALLOWED") -> "Firebase chưa bật Email/Password trong Authentication."
            else -> error?.localizedMessage ?: "Có lỗi xảy ra. Hãy thử lại."
        })
        busy = false
    }

    Column(
        Modifier.fillMaxSize().background(PageBg).padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            if (registering) "Tạo tài khoản Omlet" else "Chào mừng trở lại",
            color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (registering) "Chỉ cần tên đăng nhập và mật khẩu. Không cần email hay mã OTP."
            else "Đăng nhập bằng tên người dùng của bạn.",
            color = Muted
        )
        Spacer(Modifier.height(22.dp))
        OutlinedTextField(
            value = if (registering) username else email,
            onValueChange = { value ->
                if (registering) username = value.filter { it.isLetterOrDigit() || it == '_' || it == '.' || it == '-' }.take(20)
                else onEmail(value.filterNot(Char::isWhitespace).take(20))
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Tên đăng nhập (3–20 ký tự)") },
            singleLine = true, enabled = !busy
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password, onValueChange = onPassword,
            modifier = Modifier.fillMaxWidth(), label = { Text("Mật khẩu") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(), enabled = !busy
        )
        if (registering) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = confirmPassword, onValueChange = { confirmPassword = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("Nhập lại mật khẩu") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(), enabled = !busy
            )
        }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = {
                busy = true
                onMessage("")
                val chosenName = (if (registering) username else email).trim()
                val key = chosenName.lowercase()
                val authEmail = "$key@accounts.omletreborn.invalid"
                if (registering) {
                    val credential = auth.createUserWithEmailAndPassword(authEmail, password)
                    credential.addOnSuccessListener { result ->
                        val uid = result.user?.uid
                        if (uid == null) {
                            busy = false
                            onMessage("Không tạo được tài khoản. Hãy thử lại.")
                        } else {
                            val usernameRef = db.collection("usernames").document(key)
                            val userRef = db.collection("users").document(uid)
                            val directoryRef = db.collection("userDirectory").document(key)
                            val directoryData = mapOf(
                                "uid" to uid,
                                "username" to chosenName,
                                "usernameSearch" to normalizeUsernameForSearch(chosenName),
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                            db.runTransaction { transaction ->
                                val existing = transaction.get(usernameRef)
                                if (existing.exists()) throw IllegalStateException("Tên đăng nhập này đã được sử dụng.")
                                transaction.set(usernameRef, mapOf(
                                    "uid" to uid,
                                    "authEmail" to authEmail,
                                    "username" to chosenName,
                                    "createdAt" to FieldValue.serverTimestamp()
                                ))
                                transaction.set(userRef, mapOf(
                                    "uid" to uid,
                                    "username" to chosenName,
                                    "bio" to "",
                                    "createdAt" to FieldValue.serverTimestamp()
                                ))
                                transaction.set(directoryRef, directoryData)
                                transaction.set(db.collection("userProfiles").document(uid), mapOf(
                                    "uid" to uid, "username" to chosenName, "avatarUrl" to "",
                                    "bio" to "", "updatedAt" to FieldValue.serverTimestamp()
                                ))
                            }.addOnSuccessListener {
                                busy = false
                                onAuthenticated(chosenName)
                            }.addOnFailureListener { failure ->
                                auth.currentUser?.delete()?.addOnCompleteListener {
                                    busy = false
                                    onMessage(failure.localizedMessage ?: "Không thể lưu tên đăng nhập. Hãy thử tên khác.")
                                }
                            }
                        }
                    }.addOnFailureListener { showError(it) }
                } else {
                    db.collection("usernames").document(key).get()
                        .addOnSuccessListener { document ->
                            val savedAuthEmail = document.getString("authEmail")
                            if (savedAuthEmail.isNullOrBlank()) {
                                busy = false
                                onMessage("Không tìm thấy tên đăng nhập. Nếu đây là tài khoản cũ, tài khoản cần được chuyển đổi.")
                            } else {
                                auth.signInWithEmailAndPassword(savedAuthEmail, password)
                                    .addOnSuccessListener {
                                        val actualUid = auth.currentUser?.uid
                                        val profileName = document.getString("username") ?: chosenName
                                        if (actualUid.isNullOrBlank()) {
                                            busy = false
                                            onAuthenticated(profileName)
                                        } else {
                                            db.collection("userDirectory").document(key).set(
                                                mapOf(
                                                    "uid" to actualUid,
                                                    "username" to profileName,
                                                    "usernameSearch" to normalizeUsernameForSearch(profileName)
                                                ),
                                                com.google.firebase.firestore.SetOptions.merge()
                                            ).addOnCompleteListener {
                                                busy = false
                                                onAuthenticated(profileName)
                                            }
                                        }
                                    }
                                    .addOnFailureListener { showError(it) }
                            }
                        }
                        .addOnFailureListener { failure ->
                            busy = false
                            onMessage(failure.localizedMessage ?: "Không tìm thấy tài khoản hoặc không thể kết nối.")
                        }
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            enabled = !busy && authReady &&
                (if (registering) username.length in 3..20 && password.length >= 6 && password == confirmPassword
                 else email.length in 3..20 && password.isNotBlank())
        ) {
            Text(if (busy) "Đang xử lý..." else if (registering) "Tạo tài khoản" else "Đăng nhập")
        }
        TextButton(
            onClick = {
                registering = !registering
                onMessage("")
                onPassword("")
                confirmPassword = ""
            },
            modifier = Modifier.align(Alignment.CenterHorizontally),
            enabled = !busy
        ) {
            Text(if (registering) "Đã có tài khoản? Đăng nhập" else "Chưa có tài khoản? Đăng ký")
        }
        if (message.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(message, color = if (message.contains("thành công")) Cyan else Color(0xFFFF8A80), fontSize = 12.sp)
        }
        if (!authReady) {
            Spacer(Modifier.height(8.dp))
            Text("Firebase chưa sẵn sàng: kiểm tra app/google-services.json.", color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ProfilePage(
    signedIn: Boolean, userEmail: String, authReady: Boolean,
    onLogin: () -> Unit, onSignOut: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    val db = remember { FirebaseFirestore.getInstance() }
    val minecraftVersion = remember(context) { detectMinecraftVersion(context) }
    var displayName by remember(uid, userEmail) { mutableStateOf(userEmail.ifBlank { "Người chơi" }) }
    var bio by remember(uid) { mutableStateOf("") }
    var avatarUrl by remember(uid) { mutableStateOf("") }
    var editBio by remember { mutableStateOf(false) }
    var editValue by remember { mutableStateOf("") }
    var editName by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var nameCooldownUntil by remember(uid) { mutableStateOf<Long?>(null) }
    var uploadingAvatar by remember { mutableStateOf(false) }
    var pendingAvatarBitmap by remember(uid) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var profileTab by remember { mutableStateOf(0) }
    var profileMessage by remember { mutableStateOf("") }
    var myFollowingCount by remember(uid) { mutableStateOf(0) }
    var myFollowersCount by remember(uid) { mutableStateOf(0) }
    val profileScope = rememberCoroutineScope()
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && uid.isNotBlank()) {
            profileScope.launch {
                try {
                    val bitmap = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    }
                    if (bitmap == null) profileMessage = "Không đọc được ảnh đã chọn."
                    else {
                        pendingAvatarBitmap = bitmap
                        profileMessage = ""
                    }
                } catch (error: Exception) {
                    profileMessage = error.message ?: "Không mở được ảnh."
                }
            }
        }
    }

    LaunchedEffect(uid, signedIn) {
        if (signedIn && uid.isNotBlank()) {
            db.collection("users").document(uid).get()
                .addOnSuccessListener { doc ->
                    displayName = doc.getString("username") ?: displayName
                    bio = doc.getString("bio").orEmpty()
                    avatarUrl = doc.getString("avatarUrl").orEmpty()
                    // Migrate existing accounts into the safe public profile collection on next profile visit.
                    db.collection("userProfiles").document(uid).set(
                        mapOf("uid" to uid, "username" to displayName, "avatarUrl" to avatarUrl,
                            "bio" to bio, "updatedAt" to FieldValue.serverTimestamp()),
                        com.google.firebase.firestore.SetOptions.merge()
                    )
                    val changedAt = doc.getTimestamp("lastUsernameChangeAt")
                    nameCooldownUntil = changedAt?.toDate()?.time?.plus(7L * 24L * 60L * 60L * 1000L)
                }
        }
    }

    DisposableEffect(uid, signedIn) {
        if (!signedIn || uid.isBlank()) {
            onDispose { }
        } else {
            val regs = mutableListOf<com.google.firebase.firestore.ListenerRegistration>()
            regs.add(db.collection("users").document(uid).collection("following")
                .addSnapshotListener { snap, _ -> myFollowingCount = snap?.size() ?: 0 })
            regs.add(db.collection("users").document(uid).collection("followers")
                .addSnapshotListener { snap, _ -> myFollowersCount = snap?.size() ?: 0 })
            onDispose { regs.forEach { it.remove() } }
        }
    }

    Column(
        Modifier.fillMaxSize().background(PageBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { newName = displayName; editName = true }) {
                Icon(Icons.Default.Edit, "Đổi tên và ảnh đại diện", tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showSettings = true }) {
                Icon(Icons.Default.Menu, "Công cụ và cài đặt", tint = Color.White)
            }
        }
        if (!signedIn) {
            Spacer(Modifier.height(32.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(104.dp).background(Color(0xFF163653), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Person, null, tint = Color(0xFF9FC9DB), modifier = Modifier.size(68.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Tài khoản của bạn", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Đăng nhập để xem hồ sơ và phiên bản Minecraft.", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = onLogin) { Text("Đăng nhập / Đăng ký") }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    NameWithDevBadge(displayName, uid, nameSize = 24.sp, nameWeight = FontWeight.ExtraBold)
                    Text("@" + normalizeUsernameForSearch(displayName), color = Muted, fontSize = 13.sp)
                }
                Box(
                    Modifier.size(100.dp)
                        .background(Brush.linearGradient(listOf(Color(0xFF183E58), Color(0xFF345D74))), CircleShape)
                        .border(1.dp, Color(0xFF8CBBCB), CircleShape)
                        .clickable { avatarPicker.launch("image/*") },
                    contentAlignment = Alignment.Center
                ) {
                    if (avatarUrl.isNotBlank()) {
                        AsyncImage(model = avatarUrl, contentDescription = "Ảnh đại diện",
                            modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    } else {
                        Icon(Icons.Default.Person, null, tint = Color(0xFFD7E5EA), modifier = Modifier.size(70.dp))
                    }
                    if (uploadingAvatar) CircularProgressIndicator(Modifier.size(28.dp), color = Cyan, strokeWidth = 2.dp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                Column {
                    Text(myFollowingCount.toString(), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Đã follow", color = Muted, fontSize = 11.sp)
                }
                Column {
                    Text(myFollowersCount.toString(), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Follower", color = Muted, fontSize = 11.sp)
                }
                Column {
                    Text("0", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Thích", color = Muted, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth()
                    .background(Color(0xFF202C3B), RoundedCornerShape(24.dp))
                    .clickable { editValue = bio; editBio = true }
                    .padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    if (bio.isBlank()) "Thêm tiểu sử" else bio,
                    color = if (bio.isBlank()) Color.White else Color(0xFFDCE7F1),
                    fontSize = 12.sp,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                Text("Sửa", color = Cyan, fontSize = 11.sp)
            }
            Spacer(Modifier.height(9.dp))
            Row(
                Modifier.align(Alignment.Start)
                    .background(Color(0xFF202C3B), RoundedCornerShape(22.dp))
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Settings, null, tint = Muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Text("Phiên bản: $minecraftVersion", color = Color.White, fontSize = 12.sp)
            }
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth().border(width = 1.dp, color = Color(0xFF182C43)),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val icons = listOf(Icons.Default.GridView, Icons.Default.Lock, Icons.Default.BookmarkBorder, Icons.Default.FavoriteBorder)
                icons.forEachIndexed { index, icon ->
                    Column(
                        Modifier.weight(1f).clickable { profileTab = index }.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(icon, null, tint = if (profileTab == index) Color.White else Muted, modifier = Modifier.size(23.dp))
                        Spacer(Modifier.height(5.dp))
                        Box(
                            Modifier.width(30.dp).height(2.dp)
                                .background(if (profileTab == index) Cyan else Color.Transparent, RoundedCornerShape(2.dp))
                        )
                    }
                }
            }
            Spacer(Modifier.height(34.dp))
            Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        when (profileTab) {
                            1 -> Icons.Default.Lock
                            2 -> Icons.Default.BookmarkBorder
                            3 -> Icons.Default.FavoriteBorder
                            else -> Icons.Default.PermMedia
                        },
                        null, tint = Muted.copy(alpha = .75f), modifier = Modifier.size(55.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        when (profileTab) {
                            1 -> "Nội dung riêng tư"
                            2 -> "Chưa có nội dung đã lưu"
                            3 -> "Chưa có nội dung yêu thích"
                            else -> "Chia sẻ video hoài niệm"
                        },
                        color = Color(0xFFDDE6F0), fontSize = 15.sp
                    )
                    Spacer(Modifier.height(13.dp))
                    Button(
                        onClick = {
                            android.widget.Toast.makeText(context, "Tính năng tải video sẽ được bổ sung sau.", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(24.dp)
                    ) { Text("Tải lên") }
                }
            }
        }
    }

    if (editName) {
        val remaining = nameCooldownUntil?.let { (it - System.currentTimeMillis()).coerceAtLeast(0L) } ?: 0L
        val canRename = remaining <= 0L
        AlertDialog(
            onDismissRequest = { editName = false },
            title = { Text("Chỉnh sửa hồ sơ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.filter { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '.' || ch == '-' }.take(20) },
                        label = { Text("Tên người dùng") },
                        singleLine = true,
                        enabled = canRename,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        if (canRename) "Bạn có thể đổi tên. Sau khi lưu, lần đổi tiếp theo sẽ mở sau 7 ngày."
                        else "Bạn chỉ được đổi tên 1 lần mỗi 7 ngày.",
                        color = Muted, fontSize = 11.sp
                    )
                    if (!canRename) {
                        val days = (remaining / 86_400_000L).toInt()
                        val hours = ((remaining % 86_400_000L) / 3_600_000L).toInt()
                        Text("Còn $days ngày $hours giờ.", color = Cyan, fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { avatarPicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Image, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (uploadingAvatar) "Đang tải ảnh..." else "Chọn ảnh đại diện")
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = canRename && newName.trim().length in 3..20,
                    onClick = {
                        val chosen = newName.trim()
                        // Username document IDs use lowercase raw usernames, matching registration/login.
                        val oldKey = displayName.lowercase(Locale.ROOT)
                        val newKey = chosen.lowercase(Locale.ROOT)
                        if (newKey.isBlank() || chosen.length !in 3..20) {
                            profileMessage = "Tên phải có 3–20 ký tự."
                        } else if (newKey == oldKey) {
                            editName = false
                        } else {
                            val userRef = db.collection("users").document(uid)
                            val oldUsernameRef = db.collection("usernames").document(oldKey)
                            val newUsernameRef = db.collection("usernames").document(newKey)
                            val oldDirectoryRef = db.collection("userDirectory").document(oldKey)
                            val newDirectoryRef = db.collection("userDirectory").document(newKey)
                            db.runTransaction { tx ->
                                val userDoc = tx.get(userRef)
                                val newNameDoc = tx.get(newUsernameRef)
                                val oldNameDoc = tx.get(oldUsernameRef)
                                val oldDirectory = tx.get(oldDirectoryRef)
                                val newDirectory = tx.get(newDirectoryRef)
                                val publicProfileRef = db.collection("userProfiles").document(uid)
                                val publicProfile = tx.get(publicProfileRef)
                                val lastChange = userDoc.getTimestamp("lastUsernameChangeAt")
                                if (lastChange != null && System.currentTimeMillis() - lastChange.toDate().time < 7L * 24L * 60L * 60L * 1000L) {
                                    throw IllegalStateException("Bạn chỉ được đổi tên 1 lần mỗi 7 ngày.")
                                }
                                if (newNameDoc.exists() && newNameDoc.getString("uid") == uid) throw IllegalStateException("Đây đã là tên hiện tại của bạn.")
                                if (!oldNameDoc.exists() || oldNameDoc.getString("uid") != uid) {
                                    throw IllegalStateException("Không tìm thấy tên tài khoản hiện tại.")
                                }
                                if (newDirectory.exists() && newDirectory.getString("uid") == uid) throw IllegalStateException("Đây đã là tên hiện tại của bạn.")
                                val authEmail = oldNameDoc.getString("authEmail") ?: FirebaseAuth.getInstance().currentUser?.email.orEmpty()
                                tx.delete(oldUsernameRef)
                                tx.delete(oldDirectoryRef)
                                tx.set(newUsernameRef, mapOf(
                                    "uid" to uid, "authEmail" to authEmail, "username" to chosen,
                                    "createdAt" to FieldValue.serverTimestamp()
                                ))
                                tx.set(newDirectoryRef, mapOf(
                                    "uid" to uid, "username" to chosen,
                                    "usernameSearch" to normalizeUsernameForSearch(chosen),
                                    "createdAt" to FieldValue.serverTimestamp()
                                ))
                                tx.update(userRef, mapOf(
                                    "username" to chosen,
                                    "lastUsernameChangeAt" to FieldValue.serverTimestamp()
                                ))
                                tx.set(publicProfileRef, mapOf(
                                    "uid" to uid, "username" to chosen,
                                    "avatarUrl" to (userDoc.getString("avatarUrl") ?: publicProfile.getString("avatarUrl").orEmpty()),
                                    "bio" to (userDoc.getString("bio") ?: publicProfile.getString("bio").orEmpty()),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                ), com.google.firebase.firestore.SetOptions.merge())
                                chosen
                            }.addOnSuccessListener { saved ->
                                displayName = saved
                                nameCooldownUntil = System.currentTimeMillis() + 7L * 24L * 60L * 60L * 1000L
                                profileMessage = "Đã đổi tên. Bạn có thể đổi tiếp sau 7 ngày."
                                editName = false
                            }.addOnFailureListener { error ->
                                profileMessage = error.message ?: "Không thể đổi tên."
                            }
                        }
                    }
                ) { Text("Lưu tên") }
            },
            dismissButton = { TextButton(onClick = { editName = false }) { Text("Đóng") } }
        )
    }

    if (profileMessage.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { if (!uploadingAvatar) profileMessage = "" },
            title = { Text(if (uploadingAvatar) "Đang tải ảnh" else "Trạng thái ảnh đại diện") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (uploadingAvatar) CircularProgressIndicator(color = Cyan)
                    Text(profileMessage)
                }
            },
            confirmButton = {
                if (!uploadingAvatar) TextButton(onClick = { profileMessage = "" }) { Text("Đóng") }
            }
        )
    }

    if (pendingAvatarBitmap != null) {
        AvatarCropDialog(
            source = pendingAvatarBitmap!!,
            onDismiss = { pendingAvatarBitmap = null },
            onConfirm = { cropped ->
                pendingAvatarBitmap = null
                uploadingAvatar = true
                profileMessage = "Đang tải ảnh đại diện lên Cloudinary..."
                android.widget.Toast.makeText(context, "Đang tải ảnh đại diện...", android.widget.Toast.LENGTH_SHORT).show()
                profileScope.launch {
                    try {
                        val url = uploadAvatarBitmapToCloudinary(cropped)
                        db.collection("users").document(uid).set(
                            mapOf("uid" to uid, "avatarUrl" to url),
                            com.google.firebase.firestore.SetOptions.merge()
                        ).addOnSuccessListener {
                            db.collection("userProfiles").document(uid).set(
                                mapOf("uid" to uid, "username" to displayName, "avatarUrl" to url,
                                    "bio" to bio, "updatedAt" to FieldValue.serverTimestamp()),
                                com.google.firebase.firestore.SetOptions.merge()
                            ).addOnSuccessListener {
                                avatarUrl = url
                                profileMessage = "Đã cập nhật ảnh đại diện thành công."
                                android.widget.Toast.makeText(context, "Đã cập nhật ảnh đại diện!", android.widget.Toast.LENGTH_LONG).show()
                                uploadingAvatar = false
                                cropped.recycle()
                            }.addOnFailureListener { error ->
                                profileMessage = "Ảnh đã lên Cloudinary và hồ sơ riêng, nhưng không đồng bộ được hồ sơ công khai: ${error.message ?: error.javaClass.simpleName}"
                                uploadingAvatar = false
                                cropped.recycle()
                            }
                        }.addOnFailureListener { error ->
                            profileMessage = "Cloudinary đã tải ảnh lên nhưng Firestore không lưu được: ${error.message ?: error.javaClass.simpleName}"
                            android.widget.Toast.makeText(context, "Lưu ảnh vào hồ sơ thất bại.", android.widget.Toast.LENGTH_LONG).show()
                            uploadingAvatar = false
                            cropped.recycle()
                        }
                    } catch (error: Exception) {
                        val detail = error.message ?: error.javaClass.simpleName
                        profileMessage = "Tải ảnh thất bại: $detail"
                        android.widget.Toast.makeText(context, "Tải ảnh thất bại: $detail", android.widget.Toast.LENGTH_LONG).show()
                        uploadingAvatar = false
                        cropped.recycle()
                    }
                }
            }
        )
    }

    if (editBio) {
        AlertDialog(
            onDismissRequest = { editBio = false },
            title = { Text("Tiểu sử") },
            text = {
                OutlinedTextField(
                    value = editValue,
                    onValueChange = { editValue = it.take(120) },
                    label = { Text("Giới thiệu về bạn") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (signedIn && uid.isNotBlank()) {
                        db.collection("users").document(uid).update("bio", editValue.trim())
                            .addOnSuccessListener {
                                db.collection("userProfiles").document(uid).set(
                                    mapOf("uid" to uid, "username" to displayName, "bio" to editValue.trim(),
                                        "avatarUrl" to avatarUrl, "updatedAt" to FieldValue.serverTimestamp()),
                                    com.google.firebase.firestore.SetOptions.merge()
                                )
                                bio = editValue.trim()
                                profileMessage = "Đã cập nhật tiểu sử."
                            }
                            .addOnFailureListener { profileMessage = "Không lưu được tiểu sử: " + (it.message ?: "lỗi không rõ") }
                    }
                    editBio = false
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { editBio = false }) { Text("Hủy") } }
        )
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Công cụ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("CÀI ĐẶT CHUNG", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("Minecraft: $minecraftVersion", color = Color.White, fontSize = 13.sp)
                    Text("Phiên bản được đọc tự động từ Minecraft PE đã cài trên thiết bị.", color = Muted, fontSize = 11.sp)
                    OutlinedButton(
                        onClick = {
                            showSettings = false
                            if (!android.provider.Settings.canDrawOverlays(context)) {
                                context.startActivity(Intent(
                                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:\${context.packageName}")
                                ))
                            } else {
                                val serviceIntent = Intent(context, ChatBubbleService::class.java)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(serviceIntent)
                                else context.startService(serviceIntent)
                                android.widget.Toast.makeText(context, "Đã bật bong bóng Omlet.", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Bật bong bóng chat nổi") }
                    if (signedIn) {
                        OutlinedButton(onClick = {
                            showSettings = false
                            onSignOut()
                        }, modifier = Modifier.fillMaxWidth()) { Text("Đăng xuất") }
                    } else {
                        Button(onClick = {
                            showSettings = false
                            onLogin()
                        }, modifier = Modifier.fillMaxWidth()) { Text("Đăng nhập / Đăng ký") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Đóng") } }
        )
    }

    if (!authReady) {
        Text("Firebase chưa sẵn sàng: kiểm tra app/google-services.json.", color = Muted, fontSize = 11.sp)
    }
}

