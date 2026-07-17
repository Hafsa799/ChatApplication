package com.example.chatapplication.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

@Composable
fun CallingScreen(
    receiverId: String,
    isIncoming: Boolean,
    onEndCall: () -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val auth = FirebaseAuth.getInstance()
    val myId = auth.currentUser?.uid ?: ""
    
    var receiverInfo by remember { mutableStateOf<User?>(null) }
    
    // States for Mute and Speaker
    var isMuted by remember { mutableStateOf(false) }
    var isSpeakerOn by remember { mutableStateOf(false) }
    var isAccepted by remember { mutableStateOf(false) }

    LaunchedEffect(receiverId) {
        db.collection("users").document(receiverId).get().addOnSuccessListener { doc ->
            receiverInfo = User(
                uid = doc.id,
                name = doc.getString("name") ?: "User",
                email = doc.getString("email") ?: "",
                status = doc.getString("status") ?: "offline",
                image = doc.getString("image") ?: ""
            )
        }
        
        // Listen for call status changes (e.g. if other person ends the call)
        val callDocId = if (isIncoming) receiverId else myId
        db.collection("calls").document(callDocId).addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            if (snapshot == null || !snapshot.exists()) {
                onEndCall() // Return if call is deleted
            } else {
                val status = snapshot.getString("status")
                if (status == "connected") {
                    isAccepted = true
                } else if (status == "ended") {
                    onEndCall()
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF10344F), Color(0xFF1976D2))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 100.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Avatar
            UserAvatar(receiverInfo, size = 120.dp)

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = receiverInfo?.name ?: "User",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Text(
                text = when {
                    isIncoming && !isAccepted -> "Incoming Call..."
                    isAccepted -> if (isMuted) "Muted" else "Connected"
                    else -> "Calling..."
                },
                fontSize = 16.sp,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 8.dp)
            )

            Spacer(modifier = Modifier.weight(1f))

            // Action Buttons
            if (isIncoming && !isAccepted) {
                // INCOMING CALL BUTTONS (ACCEPT / DECLINE)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 80.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Decline
                    IconButton(
                        onClick = {
                            db.collection("calls").document(receiverId).delete()
                            onEndCall()
                        },
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .background(Color.Red)
                    ) {
                        Icon(Icons.Default.CallEnd, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    }

                    // Accept
                    IconButton(
                        onClick = {
                            db.collection("calls").document(receiverId).update("status", "connected")
                            isAccepted = true
                        },
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .background(Color.Green)
                    ) {
                        Icon(Icons.Default.Call, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
            } else {
                // OUTGOING / CONNECTED CALL BUTTONS
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 80.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallActionIcon(
                        icon = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                        label = if (isMuted) "Muted" else "Mute",
                        isActive = isMuted,
                        onClick = { isMuted = !isMuted }
                    )
                    
                    IconButton(
                        onClick = {
                            val callDocId = if (isIncoming) receiverId else myId
                            db.collection("calls").document(callDocId).delete()
                            onEndCall()
                        },
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .background(Color.Red)
                    ) {
                        Icon(Icons.Default.CallEnd, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    }

                    CallActionIcon(
                        icon = if (isSpeakerOn) Icons.Default.VolumeUp else Icons.Default.VolumeDown,
                        label = "Speaker",
                        isActive = isSpeakerOn,
                        onClick = { isSpeakerOn = !isSpeakerOn }
                    )
                }
            }
        }
    }
}

@Composable
fun CallActionIcon(
    icon: ImageVector, 
    label: String, 
    isActive: Boolean, 
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(if (isActive) Color.White else Color.White.copy(alpha = 0.1f))
        ) {
            Icon(
                icon, 
                contentDescription = label, 
                tint = if (isActive) Color(0xFF10344F) else Color.White
            )
        }
        Text(
            text = label,
            fontSize = 12.sp,
            color = Color.White,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}
