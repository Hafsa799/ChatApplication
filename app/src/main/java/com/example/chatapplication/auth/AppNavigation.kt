
package com.example.chatapplication.auth

import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

@Composable
fun AppNavigation() {

    val navController = rememberNavController()
    val auth = FirebaseAuth.getInstance()
    val db = FirebaseFirestore.getInstance()

    var user by remember {
        mutableStateOf(auth.currentUser)
    }

    // 📞 INCOMING CALL LISTENER
    LaunchedEffect(user) {
        if (user != null) {
            db.collection("calls")
                .whereEqualTo("receiverId", user?.uid)
                .whereEqualTo("status", "dialing")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) return@addSnapshotListener
                    val callDoc = snapshot?.documents?.firstOrNull()
                    if (callDoc != null) {
                        val callerId = callDoc.getString("callerId") ?: ""
                        // Check if we are already on a calling screen
                        if (navController.currentBackStackEntry?.destination?.route?.contains("calling") == false) {
                            navController.navigate("calling/$callerId?isIncoming=true")
                        }
                    }
                }
        }
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener {
            user = it.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose {
            auth.removeAuthStateListener(listener)
        }
    }

    NavHost(
        navController = navController,
        startDestination =
            if (user == null)
                "auth"
            else
                "home"
    ) {

        // 🔐 AUTH
        composable("auth") {
            AuthScreen(
                onAuthSuccess = {
                    user = auth.currentUser
                    navController.navigate("home") {
                        popUpTo("auth") { inclusive = true }
                    }
                }
            )
        }

        // 🏠 HOME
        composable("home") {
            HomeScreen(
                onLogout = {
                    auth.signOut()
                    user = null
                    navController.navigate("auth") {
                        popUpTo("home") { inclusive = true }
                    }
                },
                onChatClick = { receiverId ->
                    navController.navigate("chat/$receiverId")
                },
                onCallClick = { receiverId ->
                    // 📞 CREATE CALL IN FIRESTORE
                    val callData = hashMapOf(
                        "callerId" to user?.uid,
                        "receiverId" to receiverId,
                        "status" to "dialing",
                        "timestamp" to System.currentTimeMillis()
                    )
                    db.collection("calls").document(user?.uid ?: "").set(callData)
                    
                    navController.navigate("calling/$receiverId?isIncoming=false")
                }
            )
        }

        // 💬 CHAT
        composable(
            route = "chat/{receiverId}"
        ) { backStackEntry ->
            val receiverId = backStackEntry.arguments?.getString("receiverId") ?: ""
            ChatScreen(
                receiverId = receiverId,
                onBack = { navController.popBackStack() }
            )
        }

        // 📞 CALLING
        composable(
            route = "calling/{receiverId}?isIncoming={isIncoming}",
            arguments = listOf(
                navArgument("isIncoming") { defaultValue = "false" }
            )
        ) { backStackEntry ->
            val receiverId = backStackEntry.arguments?.getString("receiverId") ?: ""
            val isIncoming = backStackEntry.arguments?.getString("isIncoming") == "true"
            
            CallingScreen(
                receiverId = receiverId,
                isIncoming = isIncoming,
                onEndCall = {
                    // Update Firestore to end call
                    val myId = auth.currentUser?.uid ?: ""
                    db.collection("calls").document(if (isIncoming) receiverId else myId).delete()
                    navController.popBackStack()
                }
            )
        }
    }
}

