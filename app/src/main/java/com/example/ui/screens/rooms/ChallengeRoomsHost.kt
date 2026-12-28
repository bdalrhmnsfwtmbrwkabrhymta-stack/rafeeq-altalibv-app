package com.example.ui.screens.rooms

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * حاوية «قاعة التحديات»: بتنتقل بين المدخل (Hub) → معالج «اعمل قعدة» → شاشة القعدة.
 *
 * الشخصية بتتحفظ على الجهاز (prefs) عشان تفضل زي ما اختارها في المرة الجاية،
 * والسيرفر بياخدها مع كل قعدة/دخول.
 */
@Composable
fun ChallengeRoomsHost(
    myUid: String,
    userName: String,
    onExit: () -> Unit,
    startInDebugRoom: Boolean = false
) {
    val context = LocalContext.current
    val repository = remember { RoomRepository(context.applicationContext) }

    // مسار التشخيص بيفتح القعدة على طول بحالة محلية — debug بس.
    val debugRoom = startInDebugRoom && ((com.example.BuildConfig.DEBUG || com.example.BuildConfig.SCREENSHOT_MODE) && !com.example.BuildConfig.STORE_BUILD)
    var screen by rememberSaveable { mutableStateOf(if (debugRoom) "room" else "hub") }   // hub | wizard | room
    var roomCode by rememberSaveable {
        mutableStateOf(if (debugRoom) DEBUG_LOCAL_ROOM_CODE else "")
    }
    var character by remember {
        mutableStateOf(
            StudyCharacter.fromJson(
                context.getSharedPreferences("study_room_character", android.content.Context.MODE_PRIVATE)
                    .getString("character", null)
            )
        )
    }

    fun persistCharacter(next: StudyCharacter) {
        character = next
        context.getSharedPreferences("study_room_character", android.content.Context.MODE_PRIVATE)
            .edit().putString("character", next.toJson()).apply()
    }

    when (screen) {
        "wizard" -> CreateRoomWizardScreen(
            repository = repository,
            userName = userName,
            onClose = { screen = "hub" },
            onRoomReady = { room, chosen ->
                persistCharacter(chosen)
                roomCode = room.code
                screen = "room"
            }
        )

        "room" -> StudyRoomScreen(
            repository = repository,
            roomCode = roomCode,
            myUid = myUid,
            myName = userName,
            myCharacter = character,
            onExit = { screen = "hub" }
        )

        else -> ChallengeRoomsHubScreen(
            repository = repository,
            userName = userName,
            character = character,
            onBack = onExit,
            onOpenWizard = { screen = "wizard" },
            onRoomJoined = { room ->
                roomCode = room.code
                screen = "room"
            }
        )
    }
}
