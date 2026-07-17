package com.example.chatapplication.auth

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.example.chatapplication.SupabaseManager
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class HomeTab {
    CHATS, DISCOVER, CALLS, SETTINGS
}

enum class SettingsSubScreen {
    MAIN, SECURITY, PRIVACY, LANGUAGE, THEME, EDIT_PROFILE
}

data class User(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val status: String = "offline",
    val image: String = "",
    val bio: String = "",
    val username: String = "",
    val phone: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onLogout: () -> Unit,
    onChatClick: (String) -> Unit,
    onCallClick: (String) -> Unit
) {
    val auth = FirebaseAuth.getInstance()
    val db = FirebaseFirestore.getInstance()
    val context = LocalContext.current
    val currentUserId = auth.currentUser?.uid ?: ""

    var currentTab by remember { mutableStateOf(HomeTab.CHATS) }
    var userList by remember { mutableStateOf(listOf<User>()) }
    var currentUserInfo by remember { mutableStateOf<User?>(null) }
    
    // Friend Requests States
    var pendingRequests by remember { mutableStateOf(listOf<User>()) }
    var mySentRequests by remember { mutableStateOf(setOf<String>()) }
    var showRequestsDialog by remember { mutableStateOf(false) }

    // Settings Sub-navigation
    var settingsSubScreen by remember { mutableStateOf(SettingsSubScreen.MAIN) }

    LaunchedEffect(currentUserId) {
        if (currentUserId.isEmpty()) return@LaunchedEffect

        // Update status to online
        db.collection("users").document(currentUserId).update("status", "online")
        
        // Listen to current user info
        db.collection("users").document(currentUserId).addSnapshotListener { doc, error ->
            if (error != null) return@addSnapshotListener
            if (doc != null && doc.exists()) {
                currentUserInfo = User(
                    uid = doc.id,
                    name = doc.getString("name") ?: "",
                    email = doc.getString("email") ?: "",
                    status = doc.getString("status") ?: "offline",
                    image = doc.getString("image") ?: "",
                    bio = doc.getString("bio") ?: "",
                    username = doc.getString("username") ?: "",
                    phone = doc.getString("phone") ?: ""
                )
            }
        }
        
        // Listen for all users
        db.collection("users").addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            val list = snapshot?.documents?.map { doc ->
                User(
                    uid = doc.id,
                    name = doc.getString("name") ?: "",
                    email = doc.getString("email") ?: "",
                    status = doc.getString("status") ?: "offline",
                    image = doc.getString("image") ?: "",
                    bio = doc.getString("bio") ?: "",
                    username = doc.getString("username") ?: "",
                    phone = doc.getString("phone") ?: ""
                )
            } ?: emptyList()
            userList = list
        }

        // Listen for incoming pending friend requests
        db.collection("friend_requests")
            .whereEqualTo("receiverId", currentUserId)
            .whereEqualTo("status", "pending")
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val senderIds = snapshot?.documents?.map { it.getString("senderId") ?: "" } ?: emptyList()
                pendingRequests = userList.filter { senderIds.contains(it.uid) }
            }

        // Listen for sent requests to update UI buttons
        db.collection("friend_requests")
            .whereEqualTo("senderId", currentUserId)
            .whereEqualTo("status", "pending")
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                mySentRequests = snapshot?.documents?.map { it.getString("receiverId") ?: "" }?.toSet() ?: emptySet()
            }
    }

    if (showRequestsDialog) {
        FriendRequestsDialog(
            requests = pendingRequests,
            onAccept = { senderId ->
                db.collection("friend_requests").document("${senderId}_$currentUserId").update("status", "accepted")
                Toast.makeText(context, "Friend Added!", Toast.LENGTH_SHORT).show()
            },
            onDecline = { senderId ->
                db.collection("friend_requests").document("${senderId}_$currentUserId").delete()
            },
            onDismiss = { showRequestsDialog = false }
        )
    }

    Scaffold(
        topBar = {
            if (currentTab != HomeTab.SETTINGS || settingsSubScreen == SettingsSubScreen.MAIN) {
                HomeTopBar(currentTab)
            }
        },
        bottomBar = {
            HomeBottomBar(currentTab) { 
                currentTab = it 
                if (it == HomeTab.SETTINGS) settingsSubScreen = SettingsSubScreen.MAIN
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (currentTab) {
                HomeTab.CHATS -> ChatsTab(userList, currentUserId, pendingRequests.size, { showRequestsDialog = true }, onChatClick)
                HomeTab.DISCOVER -> DiscoverTab(userList, currentUserId, mySentRequests, 
                    onAddFriend = { receiverId ->
                        val requestId = "${currentUserId}_$receiverId"
                        val request = hashMapOf(
                            "senderId" to currentUserId,
                            "receiverId" to receiverId,
                            "status" to "pending",
                            "timestamp" to System.currentTimeMillis()
                        )
                        db.collection("friend_requests").document(requestId).set(request)
                            .addOnSuccessListener { Toast.makeText(context, "Request Sent!", Toast.LENGTH_SHORT).show() }
                    },
                    onCancelRequest = { receiverId ->
                        val requestId = "${currentUserId}_$receiverId"
                        db.collection("friend_requests").document(requestId).delete()
                            .addOnSuccessListener { Toast.makeText(context, "Request Canceled!", Toast.LENGTH_SHORT).show() }
                    }
                )
                HomeTab.CALLS -> CallsTab(userList, currentUserId, onCallClick)
                HomeTab.SETTINGS -> SettingsTab(currentUserInfo, settingsSubScreen, { settingsSubScreen = it }, onLogout)
            }
        }
    }
}

@Composable
fun FriendRequestsDialog(requests: List<User>, onAccept: (String) -> Unit, onDecline: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Friend Requests", fontWeight = FontWeight.Bold) },
        text = {
            if (requests.isEmpty()) {
                Text("No pending requests")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                    items(requests) { user ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(user, size = 40.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(user.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            TextButton(onClick = { onAccept(user.uid) }) {
                                Text("Accept", color = Color(0xFF4CAF50))
                            }
                            TextButton(onClick = { onDecline(user.uid) }) {
                                Text("Decline", color = Color.Red)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun HomeTopBar(currentTab: HomeTab) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "MY MESSENGER",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF1B5E20),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = when (currentTab) {
                        HomeTab.CHATS -> "Chats"
                        HomeTab.DISCOVER -> "People"
                        HomeTab.CALLS -> "Calls"
                        HomeTab.SETTINGS -> "Settings"
                        else -> ""
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            IconButton(
                onClick = { /* Search */ },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(Icons.Default.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.onBackground)
            }
        }
    }
}

@Composable
fun HomeBottomBar(selectedTab: HomeTab, onTabSelected: (HomeTab) -> Unit) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp
    ) {
        NavigationBarItem(
            selected = selectedTab == HomeTab.CHATS,
            onClick = { onTabSelected(HomeTab.CHATS) },
            icon = { Icon(Icons.Default.Email, null) },
            label = { Text("Chats") }
        )
        NavigationBarItem(
            selected = selectedTab == HomeTab.DISCOVER,
            onClick = { onTabSelected(HomeTab.DISCOVER) },
            icon = { Icon(Icons.Default.Public, null) },
            label = { Text("Discover") }
        )
        NavigationBarItem(
            selected = selectedTab == HomeTab.CALLS,
            onClick = { onTabSelected(HomeTab.CALLS) },
            icon = { Icon(Icons.Default.Call, null) },
            label = { Text("Calls") }
        )
        NavigationBarItem(
            selected = selectedTab == HomeTab.SETTINGS,
            onClick = { onTabSelected(HomeTab.SETTINGS) },
            icon = { Icon(Icons.Default.Settings, null) },
            label = { Text("Settings") }
        )
    }
}

@Composable
fun ChatsTab(userList: List<User>, currentUserId: String, requestCount: Int, onRequestClick: () -> Unit, onChatClick: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            item { SummaryCard("Unread", "0") }
            item { SummaryCard("Online", userList.count { it.status == "online" && it.uid != currentUserId }.toString()) }
            item { 
                Box(modifier = Modifier.clickable { onRequestClick() }) {
                    SummaryCard("Requests", requestCount.toString()) 
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val filteredUsers = userList.filter { it.uid != currentUserId }
        if (filteredUsers.isEmpty()) {
            EmptyState("No conversations yet", "Start chatting with your friends now")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredUsers) { user ->
                    UserConversationItem(user) { onChatClick(user.uid) }
                }
            }
        }
    }
}

@Composable
fun DiscoverTab(
    userList: List<User>, 
    currentUserId: String, 
    sentRequests: Set<String>, 
    onAddFriend: (String) -> Unit,
    onCancelRequest: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredUsers = userList.filter { it.uid != currentUserId && (it.name.contains(searchQuery, true) || it.email.contains(searchQuery, true)) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            placeholder = { Text("Find people...") },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = Color.Gray) },
            shape = RoundedCornerShape(30.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            )
        )

        Text(
            text = "PEOPLE ON MY MESSENGER",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(vertical = 15.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(15.dp),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            items(filteredUsers) { user ->
                DiscoverUserItem(
                    user, 
                    isRequested = sentRequests.contains(user.uid), 
                    onAddClick = { onAddFriend(user.uid) },
                    onCancelClick = { onCancelRequest(user.uid) }
                )
            }
        }
    }
}

@Composable
fun CallsTab(userList: List<User>, currentUserId: String, onCallClick: (String) -> Unit) {
    val callList = userList.filter { it.uid != currentUserId }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        if (callList.isEmpty()) {
            EmptyState("No contacts found", "Your contacts will appear here")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(15.dp),
                contentPadding = PaddingValues(top = 10.dp, bottom = 20.dp)
            ) {
                items(callList) { user ->
                    CallItem(user) {
                        onCallClick(user.uid)
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsTab(
    user: User?, 
    currentSubScreen: SettingsSubScreen,
    onSubScreenChange: (SettingsSubScreen) -> Unit,
    onLogout: () -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val auth = FirebaseAuth.getInstance()
    val storage = FirebaseStorage.getInstance()
    val context = LocalContext.current
    val currentUserId = auth.currentUser?.uid ?: ""

    BackHandler(enabled = currentSubScreen != SettingsSubScreen.MAIN) {
        onSubScreenChange(SettingsSubScreen.MAIN)
    }

    when (currentSubScreen) {
        SettingsSubScreen.MAIN -> {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)
            ) {
                Spacer(modifier = Modifier.height(25.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(25.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier.padding(25.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        UserAvatar(user, size = 100.dp)
                        
                        Spacer(modifier = Modifier.height(15.dp))
                        Text(
                            text = user?.name ?: "Guest User",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = user?.email ?: "No Email",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.Gray
                        )
                        if (user?.bio?.isNotEmpty() == true) {
                            Text(
                                text = user.bio,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.height(15.dp))
                        Button(
                            onClick = { onSubScreenChange(SettingsSubScreen.EDIT_PROFILE) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text("Edit Profile", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(30.dp))

                LazyColumn(modifier = Modifier.weight(1f)) {
                    item { SettingCategory("NOTIFICATIONS") }
                    item { SettingItem("Message Notifications", Icons.Default.Notifications, true) }
                    item { SettingItem("Calls", Icons.Default.Call, true) }

                    item { SettingCategory("PRIVACY") }
                    item { SettingItem("Read Receipts", Icons.Default.Visibility, true) }
                    item { SettingItem("Typing Indicator", Icons.Default.Edit, true) }

                    item { SettingCategory("GENERAL") }
                    item { SettingItemWithAction("Account Security", Icons.Default.Security) { onSubScreenChange(SettingsSubScreen.SECURITY) } }
                    item { SettingItemWithAction("Language", Icons.Default.Language) { onSubScreenChange(SettingsSubScreen.LANGUAGE) } }
                    item { SettingItemWithAction("Privacy Policy", Icons.Default.Description) { onSubScreenChange(SettingsSubScreen.PRIVACY) } }
                    item { SettingItemWithAction("Theme", Icons.Default.Palette) { onSubScreenChange(SettingsSubScreen.THEME) } }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp).clickable { 
                                val uid = auth.currentUser?.uid
                                if (uid != null) {
                                    db.collection("users").document(uid).update("status", "offline")
                                }
                                onLogout() 
                            },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.ExitToApp, null, tint = Color.Red, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Log Out", color = Color.Red, fontWeight = FontWeight.Bold)
                        }
                    }

                    item {
                        Button(
                            onClick = { Toast.makeText(context, "Account deletion requires re-auth", Toast.LENGTH_LONG).show() },
                            modifier = Modifier.fillMaxWidth().height(55.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF5350)),
                            shape = RoundedCornerShape(15.dp)
                        ) {
                            Text("Delete Account", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                    }
                }
            }
        }
        SettingsSubScreen.SECURITY -> SecurityScreen { onSubScreenChange(SettingsSubScreen.MAIN) }
        SettingsSubScreen.PRIVACY -> PrivacyScreen { onSubScreenChange(SettingsSubScreen.MAIN) }
        SettingsSubScreen.LANGUAGE -> LanguageScreen { onSubScreenChange(SettingsSubScreen.MAIN) }
        SettingsSubScreen.THEME -> ThemeScreen { onSubScreenChange(SettingsSubScreen.MAIN) }
        SettingsSubScreen.EDIT_PROFILE -> EditProfileScreen(user) { onSubScreenChange(SettingsSubScreen.MAIN) }
    }
}

@Composable
fun EditProfileScreen(user: User?, onBack: () -> Unit) {
    val db = FirebaseFirestore.getInstance()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUserId = user?.uid ?: ""

    var name by remember { mutableStateOf(user?.name ?: "") }
    var username by remember { mutableStateOf(user?.username ?: "") }
    var bio by remember { mutableStateOf(user?.bio ?: "") }
    var phone by remember { mutableStateOf(user?.phone ?: "") }
    
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var currentImageUrl by remember { mutableStateOf(user?.image ?: "") }
    var isSaving by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? -> selectedImageUri = uri }

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader("Edit Profile", onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                // Avatar Selection
                Box(
                    modifier = Modifier.size(120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (selectedImageUri != null) {
                        AsyncImage(
                            model = selectedImageUri,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else if (currentImageUrl.isNotEmpty()) {
                        AsyncImage(
                            model = currentImageUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFFE3F2FD)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(name.take(1).uppercase(), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1976D2))
                        }
                    }

                    IconButton(
                        onClick = { launcher.launch("image/*") },
                        modifier = Modifier.align(Alignment.BottomEnd).background(Color(0xFF1976D2), CircleShape).size(36.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(modifier = Modifier.height(15.dp))
                
                if (currentImageUrl.isNotEmpty() || selectedImageUri != null) {
                    TextButton(onClick = { 
                        selectedImageUri = null
                        currentImageUrl = ""
                    }) {
                        Text("Remove Photo", color = Color.Red)
                    }
                }

                Spacer(modifier = Modifier.height(25.dp))
            }

            item {
                ProfileEditField(label = "Display Name", value = name, onValueChange = { name = it }, icon = Icons.Default.Person)
                Spacer(modifier = Modifier.height(15.dp))
                ProfileEditField(label = "Username", value = username, onValueChange = { username = it }, icon = Icons.Default.AlternateEmail, placeholder = "e.g. john_doe")
                Spacer(modifier = Modifier.height(15.dp))
                ProfileEditField(label = "Bio", value = bio, onValueChange = { bio = it }, icon = Icons.Default.Info, placeholder = "Hey there! I'm using My Messenger.", singleLine = false, maxLines = 3)
                Spacer(modifier = Modifier.height(15.dp))
                ProfileEditField(label = "Phone Number", value = phone, onValueChange = { phone = it }, icon = Icons.Default.Phone, placeholder = "+1 234 567 890")
                
                Spacer(modifier = Modifier.height(30.dp))

                Button(
                    onClick = {
                        if (name.isBlank()) {
                            Toast.makeText(context, "Name cannot be empty", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        isSaving = true
                        
                        val updateMap = mutableMapOf<String, Any>(
                            "name" to name,
                            "username" to username,
                            "bio" to bio,
                            "phone" to phone,
                            "image" to currentImageUrl
                        )

                        fun saveToFirestore() {
                            db.collection("users").document(currentUserId).update(updateMap)
                                .addOnSuccessListener {
                                    isSaving = false
                                    Toast.makeText(context, "Changes Saved!", Toast.LENGTH_SHORT).show()
                                    onBack()
                                }
                                .addOnFailureListener { e ->
                                    isSaving = false
                                    Toast.makeText(context, "Update Failed: ${e.message}", Toast.LENGTH_LONG).show()
                                }
                        }

                        if (selectedImageUri != null) {
                            scope.launch {
                                try {
                                    val bytes = context.contentResolver.openInputStream(selectedImageUri!!)?.use { it.readBytes() }
                                    if (bytes != null) {
                                        val fileName = "profile_${currentUserId}_${System.currentTimeMillis()}.jpg"
                                        val bucket = SupabaseManager.client.storage.from("avatars")
                                        
                                        // Upload to Supabase
                                        bucket.upload(fileName, bytes, upsert = true)

                                        // Get Public URL
                                        val url = bucket.publicUrl(fileName)
                                        updateMap["image"] = url
                                        
                                        withContext(Dispatchers.Main) {
                                            saveToFirestore()
                                        }
                                    } else {
                                        withContext(Dispatchers.Main) {
                                            isSaving = false
                                            Toast.makeText(context, "Could not read image", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } catch (e: Exception) {
                                    withContext(Dispatchers.Main) {
                                        isSaving = false
                                        // Fallback: If Supabase fails (e.g. URL/Key not set), save text only
                                        if (e.message?.contains("404") == true || e.message?.contains("Invalid URL") == true) {
                                            Toast.makeText(context, "Supabase not configured. Saving text only.", Toast.LENGTH_LONG).show()
                                            saveToFirestore()
                                        } else {
                                            Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        } else {
                            saveToFirestore()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(55.dp),
                    shape = RoundedCornerShape(15.dp),
                    enabled = !isSaving
                ) {
                    if (isSaving) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                    else Text("Save Changes", fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
fun ProfileEditField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    icon: ImageVector,
    placeholder: String = "",
    singleLine: Boolean = true,
    maxLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { if (placeholder.isNotEmpty()) Text(placeholder, color = Color.Gray) },
        leadingIcon = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        singleLine = singleLine,
        maxLines = maxLines,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        )
    )
}

@Composable
fun SubScreenHeader(title: String, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = "MY MESSENGER",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF1B5E20),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

@Composable
fun SecurityScreen(onBack: () -> Unit) {
    var appLockEnabled by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader("Security", onBack)
        Column(modifier = Modifier.padding(20.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(25.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("App Lock (PIN)", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text("Require a PIN to open the app", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                    }
                    Switch(checked = appLockEnabled, onCheckedChange = { appLockEnabled = it })
                }
            }
            Spacer(modifier = Modifier.height(15.dp))
            OutlinedButton(
                onClick = { /* Reset logic */ },
                modifier = Modifier.fillMaxWidth().height(55.dp),
                shape = RoundedCornerShape(15.dp),
                border = borderStroke(color = MaterialTheme.colorScheme.outline)
            ) {
                Text("Reset Password by Email", color = MaterialTheme.colorScheme.onBackground)
            }
        }
    }
}

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader("Privacy", onBack)
        Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(25.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp
            ) {
                Text(
                    text = "At My Messenger, we value your privacy. Messages are stored securely in your Firebase project and only shared with the people you message.\n\nWe do not sell your data to third parties.",
                    modifier = Modifier.padding(25.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    lineHeight = 20.sp
                )
            }
            Spacer(modifier = Modifier.height(15.dp))
            OutlinedButton(
                onClick = { /* Download logic */ },
                modifier = Modifier.fillMaxWidth().height(55.dp),
                shape = RoundedCornerShape(15.dp),
                border = borderStroke(color = MaterialTheme.colorScheme.outline)
            ) {
                Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onBackground)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Download My Data", color = MaterialTheme.colorScheme.onBackground)
            }
        }
    }
}

@Composable
fun LanguageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE) }
    val languages = listOf("English (US)", "Español", "Français", "Deutsch", "हिन्दी (Hindi)", "日本語", "Português", "Bangla")
    var selectedLanguage by remember { mutableStateOf(prefs.getString("language", "English (US)") ?: "English (US)") }

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader("Language", onBack)
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text(
                text = "Choosing a language updates your preference. Full app translation is still in progress — the interface currently displays in English.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray,
                modifier = Modifier.padding(vertical = 15.dp)
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(25.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp
            ) {
                LazyColumn {
                    items(languages) { lang ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { 
                                    selectedLanguage = lang
                                    prefs.edit().putString("language", lang).apply()
                                    Toast.makeText(context, "Language set to $lang.", Toast.LENGTH_SHORT).show()
                                }
                                .padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(lang, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                            if (selectedLanguage == lang) {
                                Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (lang != languages.last()) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ThemeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE) }
    
    var themeSelection by remember { mutableStateOf(prefs.getInt("theme", 0)) }
    var followSystem by remember { mutableStateOf(themeSelection == 0) }

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenHeader("Theme", onBack)
        Column(modifier = Modifier.padding(20.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                ThemeCard("Light Mode", Color.White, Color.Black, themeSelection == 1) { 
                    themeSelection = 1
                    followSystem = false
                    prefs.edit().putInt("theme", 1).apply()
                }
                ThemeCard("Dark Mode", Color(0xFF1A212E), Color.White, themeSelection == 2) { 
                    themeSelection = 2
                    followSystem = false
                    prefs.edit().putInt("theme", 2).apply()
                }
            }
            Spacer(modifier = Modifier.height(25.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(25.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Follow System Theme", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Switch(
                        checked = followSystem, 
                        onCheckedChange = { 
                            followSystem = it
                            if (it) {
                                themeSelection = 0
                                prefs.edit().putInt("theme", 0).apply()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun RowScope.ThemeCard(title: String, bgColor: Color, textColor: Color, isSelected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .weight(1f)
            .height(120.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(25.dp),
        color = bgColor,
        shadowElevation = 2.dp,
        border = if (isSelected) borderStroke(2.dp, Color(0xFF1976D2)) else null
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(modifier = Modifier.size(60.dp, 40.dp).background(bgColor, RoundedCornerShape(10.dp)).border(1.dp, Color.LightGray, RoundedCornerShape(10.dp)))
            Spacer(modifier = Modifier.height(10.dp))
            Text(title, color = textColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

@Composable
fun borderStroke(width: androidx.compose.ui.unit.Dp = 1.dp, color: Color = Color(0xFFF1F5F9)) = 
    androidx.compose.foundation.BorderStroke(width, color)

@Composable
fun SettingCategory(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 20.dp, bottom = 10.dp)
    )
}

@Composable
fun SettingItem(title: String, icon: ImageVector, checked: Boolean) {
    var isChecked by remember { mutableStateOf(checked) }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        shape = RoundedCornerShape(15.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(35.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(15.dp))
            Text(title, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
            Switch(checked = isChecked, onCheckedChange = { isChecked = it })
        }
    }
}

@Composable
fun SettingItemWithAction(title: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable { onClick() },
        shape = RoundedCornerShape(15.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(35.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = Color.Gray, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(15.dp))
            Text(title, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
            TextButton(onClick = onClick) {
                Text("View", color = Color.Gray)
            }
        }
    }
}

@Composable
fun DiscoverUserItem(user: User, isRequested: Boolean, onAddClick: () -> Unit, onCancelClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(25.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    UserAvatar(user, size = 50.dp)
                    if (user.status == "online") {
                        Box(
                            modifier = Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape).background(Color.White).padding(2.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxSize().clip(CircleShape).background(Color.Green))
                        }
                    }
                }
                Spacer(modifier = Modifier.width(15.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(user.name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        if (user.status == "online") {
                            Spacer(modifier = Modifier.width(10.dp))
                            Surface(color = Color(0xFFE8F5E9), shape = RoundedCornerShape(10.dp)) {
                                Text("Online", modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFF4CAF50))
                            }
                        }
                    }
                    Text(
                        text = if (user.bio.isNotEmpty()) user.bio else "Hey there! I'm using My Messenger.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.height(15.dp))
            Row {
                Button(
                    onClick = { if (!isRequested) onAddClick() },
                    enabled = !isRequested,
                    modifier = Modifier.width(130.dp).height(40.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRequested) Color.Gray else MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(if (isRequested) "Requested" else "Add Friend", style = MaterialTheme.typography.labelLarge)
                }
                
                if (isRequested) {
                    Spacer(modifier = Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = onCancelClick,
                        modifier = Modifier.width(100.dp).height(40.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Cancel", color = Color.Red, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun CallItem(user: User, onCallClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UserAvatar(user, size = 50.dp)
            Spacer(modifier = Modifier.width(15.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(user.name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Call, null, tint = Color.Gray, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Voice Call", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
            }
            IconButton(onClick = onCallClick) {
                Icon(Icons.Default.Call, null, tint = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
fun EmptyState(title: String, subtitle: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.size(250.dp, 150.dp).padding(16.dp),
            shape = RoundedCornerShape(25.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                    modifier = Modifier.padding(top = 8.dp),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun SummaryCard(title: String, count: String) {
    Surface(
        modifier = Modifier
            .width(110.dp)
            .height(90.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = Color.Gray)
            Text(count, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun UserConversationItem(user: User, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center) {
                UserAvatar(user, size = 50.dp)
                if (user.status == "online") {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .padding(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(Color.Green)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = user.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (user.username.isNotEmpty()) "@${user.username}" else user.email,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                    maxLines = 1
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (user.status == "online") "Active" else "Offline",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (user.status == "online") Color(0xFF4CAF50) else Color.Gray
                )
            }
        }
    }
}
