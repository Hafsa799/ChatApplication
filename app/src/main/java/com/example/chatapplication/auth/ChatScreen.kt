package com.example.chatapplication.auth

import android.Manifest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.example.chatapplication.SupabaseManager
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import android.content.Intent
import android.media.MediaRecorder
import android.media.MediaPlayer
import android.os.Build
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.clickable

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    receiverId: String,
    onBack: () -> Unit
) {
    val auth = FirebaseAuth.getInstance()
    val db = FirebaseFirestore.getInstance()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUser = auth.currentUser?.uid ?: ""

    var messageText by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf(listOf<Message>()) }
    var receiverInfo by remember { mutableStateOf<User?>(null) }
    
    // States for Edit and Reply
    var editingMessage by remember { mutableStateOf<Message?>(null) }
    var replyingToMessage by remember { mutableStateOf<Message?>(null) }

    val listState = rememberLazyListState()
    val roomId = if (currentUser < receiverId) "${currentUser}_$receiverId" else "${receiverId}_$currentUser"

    // Image Viewer State
    var fullScreenImageUrl by remember { mutableStateOf<String?>(null) }

    // Image/File/Voice States
    var isUploading by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var audioFile by remember { mutableStateOf<File?>(null) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { uploadFile(it, MessageType.IMAGE, context, db, roomId, currentUser, receiverId, replyingToMessage) { replyingToMessage = null } }
    }
    
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { uploadFile(it, MessageType.FILE, context, db, roomId, currentUser, receiverId, replyingToMessage) { replyingToMessage = null } }
    }

    // Permission check for microphone
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            // Re-trigger the logic if possible or tell user to click again
            Toast.makeText(context, "Permission granted. Click again to record.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Microphone permission required", Toast.LENGTH_SHORT).show()
        }
    }

    // Fetch Receiver Info
    LaunchedEffect(receiverId) {
        db.collection("users").document(receiverId).addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            if (snapshot != null) {
                receiverInfo = snapshot.toObject(User::class.java)
            }
        }
    }

    // Receive Messages
    LaunchedEffect(roomId) {
        db.collection("chats")
            .document(roomId)
            .collection("messages")
            .orderBy("timestamp")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("ChatScreen", "Listen failed.", error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    messages = snapshot.documents.map { doc ->
                        Message(
                            messageId = doc.id,
                            text = doc.getString("text") ?: "",
                            senderId = doc.getString("senderId") ?: "",
                            receiverId = doc.getString("receiverId") ?: "",
                            timestamp = doc.getLong("timestamp") ?: 0,
                            isEdited = doc.getBoolean("isEdited") ?: false,
                            deletedFor = doc.get("deletedFor") as? List<String> ?: listOf(),
                            replyTo = doc.getString("replyTo"),
                            replyText = doc.getString("replyText"),
                            type = doc.getString("type") ?: "TEXT",
                            fileUrl = doc.getString("fileUrl"),
                            fileName = doc.getString("fileName")
                        )
                    }
                }
            }
    }

    // Auto scroll
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(receiverInfo, size = 40.dp)
                        
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = receiverInfo?.name ?: "Chat",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (receiverInfo?.status == "online") "Online" else "Offline",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (receiverInfo?.status == "online") Color(0xFF4CAF50) else Color.Gray
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
                    }
                },
                actions = {
                    var showTopMenu by remember { mutableStateOf(false) }
                    IconButton(onClick = { showTopMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    DropdownMenu(
                        expanded = showTopMenu,
                        onDismissRequest = { showTopMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Clear Chat") },
                            onClick = {
                                messages.forEach { msg ->
                                    db.collection("chats")
                                        .document(roomId)
                                        .collection("messages")
                                        .document(msg.messageId)
                                        .delete()
                                }
                                showTopMenu = false
                                Toast.makeText(context, "Chat Cleared", Toast.LENGTH_SHORT).show()
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = Color.Red)
                            }
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val visibleMessages = messages.filter { !it.deletedFor.contains(currentUser) }
            
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(visibleMessages) { msg ->
                    val isMe = msg.senderId == currentUser
                    ChatBubble(
                        message = msg,
                        isMe = isMe,
                        onDeleteForEveryone = {
                            db.collection("chats").document(roomId).collection("messages").document(msg.messageId).delete()
                        },
                        onDeleteForMe = {
                            db.collection("chats").document(roomId).collection("messages").document(msg.messageId)
                                .update("deletedFor", msg.deletedFor + currentUser)
                        },
                        onEdit = {
                            editingMessage = msg
                            messageText = msg.text
                            replyingToMessage = null
                        },
                        onReply = {
                            replyingToMessage = msg
                            editingMessage = null
                        },
                        onImageClick = { url ->
                            fullScreenImageUrl = url
                        },
                        onFileClick = { url ->
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Cannot open file", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }

            // Image Viewer Dialog
            if (fullScreenImageUrl != null) {
                Dialog(
                    onDismissRequest = { fullScreenImageUrl = null },
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .clickable { fullScreenImageUrl = null },
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = fullScreenImageUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                }
            }

            // Uploading Indicator
            if (isUploading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Reply/Edit Preview Bar
            if (editingMessage != null || replyingToMessage != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    tonalElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (editingMessage != null) Icons.Default.Edit else Icons.Default.Reply,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (editingMessage != null) "Editing message" else "Replying to ${if (replyingToMessage?.senderId == currentUser) "yourself" else receiverInfo?.name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = (editingMessage ?: replyingToMessage)?.text ?: "Media Message",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            editingMessage = null
                            replyingToMessage = null
                            messageText = ""
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            // Input Area
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .navigationBarsPadding()
                        .imePadding(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { imagePicker.launch("image/*") }) {
                        Icon(Icons.Default.Add, contentDescription = "Image", tint = MaterialTheme.colorScheme.primary)
                    }
                    
                    IconButton(onClick = { filePicker.launch("*/*") }) {
                        Icon(Icons.Default.AttachFile, contentDescription = "File", tint = MaterialTheme.colorScheme.primary)
                    }

                    IconButton(onClick = { messageText += "😊" }) {
                        Icon(Icons.Default.SentimentSatisfiedAlt, contentDescription = "Emoji", tint = MaterialTheme.colorScheme.primary)
                    }

                    TextField(
                        value = messageText,
                        onValueChange = { messageText = it },
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(24.dp)),
                        placeholder = { Text("Type a message...", color = Color.Gray) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                        ),
                        maxLines = 4
                    )
                    
                    Spacer(modifier = Modifier.width(8.dp))

                    if (messageText.isBlank() && !isRecording) {
                        IconButton(
                            onClick = {
                                // Request permission or start recording
                                val permissionCheck = androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                                if (permissionCheck == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                    val file = File(context.cacheDir, "audio_${System.currentTimeMillis()}.mp3")
                                    audioFile = file
                                    recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        MediaRecorder(context)
                                    } else {
                                        @Suppress("DEPRECATION")
                                        MediaRecorder()
                                    }.apply {
                                        try {
                                            setAudioSource(MediaRecorder.AudioSource.MIC)
                                            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                                            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                                            setOutputFile(file.absolutePath)
                                            prepare()
                                            start()
                                            isRecording = true
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Recording failed: ${e.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = "Record", tint = MaterialTheme.colorScheme.primary)
                        }
                    } else if (isRecording) {
                        IconButton(
                            onClick = {
                                isRecording = false
                                try {
                                    recorder?.apply {
                                        stop()
                                        release()
                                    }
                                } catch (e: Exception) { }
                                recorder = null
                                
                                audioFile?.let { file ->
                                    isUploading = true
                                    scope.launch {
                                        uploadAudio(file, context, db, roomId, currentUser, receiverId, replyingToMessage) {
                                            isUploading = false
                                            replyingToMessage = null
                                        }
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop", tint = Color.Red)
                        }
                    } else {
                        IconButton(
                            onClick = {
                                if (messageText.isNotBlank()) {
                                    val currentMessage = messageText
                                    
                                    if (editingMessage != null) {
                                        db.collection("chats")
                                            .document(roomId)
                                            .collection("messages")
                                            .document(editingMessage!!.messageId)
                                            .update("text", currentMessage, "isEdited", true)
                                        editingMessage = null
                                        messageText = ""
                                    } else {
                                        messageText = "" 
                                        
                                        val data = hashMapOf(
                                            "text" to currentMessage,
                                            "senderId" to currentUser,
                                            "receiverId" to receiverId,
                                            "timestamp" to System.currentTimeMillis(),
                                            "isEdited" to false,
                                            "deletedFor" to listOf<String>(),
                                            "replyTo" to replyingToMessage?.messageId,
                                            "replyText" to replyingToMessage?.text,
                                            "type" to "TEXT"
                                        )
                                        
                                        db.collection("chats")
                                            .document(roomId)
                                            .collection("messages")
                                            .add(data)
                                            .addOnSuccessListener {
                                                replyingToMessage = null
                                            }
                                            .addOnFailureListener { e ->
                                                messageText = currentMessage
                                                Toast.makeText(context, "Send Failed: ${e.message}", Toast.LENGTH_SHORT).show()
                                            }
                                    }
                                }
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(if (editingMessage != null) Icons.Default.Edit else Icons.Default.Send, contentDescription = "Send", tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
        }
    }
}

private fun uploadFile(
    uri: Uri, 
    type: MessageType, 
    context: android.content.Context, 
    db: FirebaseFirestore, 
    roomId: String, 
    senderId: String, 
    receiverId: String,
    replyTo: Message?,
    onComplete: () -> Unit
) {
    val scope = CoroutineScope(Dispatchers.IO)
    scope.launch {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) {
                val fileName = "file_${System.currentTimeMillis()}_${uri.lastPathSegment}"
                val bucket = SupabaseManager.client.storage.from("chat_files")
                bucket.upload(fileName, bytes)
                val url = bucket.publicUrl(fileName)
                
                val data = hashMapOf(
                    "senderId" to senderId,
                    "receiverId" to receiverId,
                    "timestamp" to System.currentTimeMillis(),
                    "type" to type.name,
                    "fileUrl" to url,
                    "fileName" to uri.lastPathSegment,
                    "replyTo" to replyTo?.messageId,
                    "replyText" to replyTo?.text
                )
                
                db.collection("chats").document(roomId).collection("messages").add(data)
                onComplete()
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Upload Failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

private suspend fun uploadAudio(
    file: File,
    context: android.content.Context,
    db: FirebaseFirestore,
    roomId: String,
    senderId: String,
    receiverId: String,
    replyTo: Message?,
    onComplete: () -> Unit
) {
    try {
        val bytes = file.readBytes()
        val fileName = "voice_${System.currentTimeMillis()}.mp3"
        val bucket = SupabaseManager.client.storage.from("chat_files")
        bucket.upload(fileName, bytes)
        val url = bucket.publicUrl(fileName)
        
        val data = hashMapOf(
            "senderId" to senderId,
            "receiverId" to receiverId,
            "timestamp" to System.currentTimeMillis(),
            "type" to "AUDIO",
            "fileUrl" to url,
            "replyTo" to replyTo?.messageId,
            "replyText" to replyTo?.text
        )
        
        db.collection("chats").document(roomId).collection("messages").add(data)
        onComplete()
    } catch (e: Exception) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, "Voice Send Failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatBubble(
    message: Message,
    isMe: Boolean,
    onDeleteForEveryone: () -> Unit,
    onDeleteForMe: () -> Unit,
    onEdit: () -> Unit,
    onReply: () -> Unit,
    onImageClick: (String) -> Unit,
    onFileClick: (String) -> Unit
) {
    val time = remember(message.timestamp) {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        sdf.format(Date(message.timestamp))
    }

    var showMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
    ) {
        Box {
            Surface(
                color = if (isMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = if (isMe) 16.dp else 4.dp,
                    bottomEnd = if (isMe) 4.dp else 16.dp
                ),
                shadowElevation = 1.dp,
                modifier = Modifier.combinedClickable(
                    onClick = { /* Handle whole bubble click if needed */ },
                    onLongClick = {
                        showMenu = true
                    }
                )
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (message.replyTo != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.padding(bottom = 4.dp)
                        ) {
                            Text(
                                text = message.replyText ?: "Media Message",
                                style = MaterialTheme.typography.bodySmall,
                                fontStyle = FontStyle.Italic,
                                modifier = Modifier.padding(8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    when (message.type) {
                        "IMAGE" -> {
                            AsyncImage(
                                model = message.fileUrl,
                                contentDescription = null,
                                modifier = Modifier
                                    .sizeIn(maxWidth = 200.dp, maxHeight = 300.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { message.fileUrl?.let { onImageClick(it) } },
                                contentScale = ContentScale.Crop
                            )
                        }
                        "AUDIO" -> {
                            AudioPlayer(message.fileUrl ?: "")
                        }
                        "FILE" -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { message.fileUrl?.let { onFileClick(it) } }
                            ) {
                                Icon(Icons.Default.AttachFile, null, tint = if(isMe) Color.White else Color.Gray)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = message.fileName ?: "File",
                                    color = if (isMe) Color.White else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                )
                            }
                        }
                        else -> {
                            Text(
                                text = message.text,
                                color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.sp
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.align(Alignment.End)) {
                        if (message.isEdited) {
                            Text(
                                text = "edited",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isMe) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f) else Color.Gray,
                                fontStyle = FontStyle.Italic
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = time,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isMe) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f) else Color.Gray,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Reply") },
                    onClick = {
                        onReply()
                        showMenu = false
                    },
                    leadingIcon = { Icon(Icons.Default.Reply, null) }
                )
                if (isMe && message.type == "TEXT") {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        onClick = {
                            onEdit()
                            showMenu = false
                        },
                        leadingIcon = { Icon(Icons.Default.Edit, null) }
                    )
                }
                if (isMe) {
                    DropdownMenuItem(
                        text = { Text("Unsend") },
                        onClick = {
                            onDeleteForEveryone()
                            showMenu = false
                        },
                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color.Red) }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete for me") },
                    onClick = {
                        onDeleteForMe()
                        showMenu = false
                    },
                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color.Red) }
                )
            }
        }
    }
}

@Composable
fun AudioPlayer(url: String) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var isPreparing by remember { mutableStateOf(false) }
    val mediaPlayer = remember { MediaPlayer() }
    
    DisposableEffect(Unit) {
        onDispose {
            try {
                mediaPlayer.stop()
                mediaPlayer.release()
            } catch (e: Exception) { }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
        IconButton(
            enabled = !isPreparing,
            onClick = {
                try {
                    if (isPlaying) {
                        mediaPlayer.pause()
                        isPlaying = false
                    } else {
                        if (mediaPlayer.isPlaying || isPreparing) return@IconButton
                        
                        isPreparing = true
                        mediaPlayer.reset()
                        mediaPlayer.setDataSource(url)
                        mediaPlayer.prepareAsync()
                        
                        mediaPlayer.setOnPreparedListener { 
                            isPreparing = false
                            it.start()
                            isPlaying = true
                        }
                        
                        mediaPlayer.setOnCompletionListener {
                            isPlaying = false
                        }
                        
                        mediaPlayer.setOnErrorListener { _, what, extra ->
                            isPreparing = false
                            isPlaying = false
                            Toast.makeText(context, "Audio error: $what", Toast.LENGTH_SHORT).show()
                            true
                        }
                    }
                } catch (e: Exception) {
                    isPreparing = false
                    Toast.makeText(context, "Cannot play audio: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        ) {
            if (isPreparing) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        
        Text(
            if (isPreparing) "Loading..." else "Voice Message",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
