package com.example.ui.screens.publicchat

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.domain.moderation.BlocksRepository
import com.example.ui.components.ReportDialog
import com.example.domain.publicchat.FeedComment
import com.example.domain.publicchat.FeedPost
import com.example.domain.publicchat.FeedRepository
import com.example.ui.MainViewModel
import com.example.ui.theme.ReadexProFontFamily
import kotlinx.coroutines.launch
import com.hawas.study.dofaati.data.CloudErrorMessages
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * «أفكار متعلم» — فيد على سيرفر اللابتوب بنفس شكل شاشة المجتمع:
 * شريط كتابة فوق، بانر قناة الواتساب، وبوستات فيها لايك وتعليق.
 *
 * مفيش أي بيانات افتراضية: كل حاجة من `GET /posts`، والبوست الجديد بيتحفظ
 * بحالة PENDING لحد ما الإدارة توافق عليه.
 */
/** زرار الحظر مخفي لحد ما قواعد blocks تتنشر (شوف firestore.rules). */
private const val BLOCK_UI_ENABLED = false

@Composable
fun AfkarMutallimScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { FeedRepository(context.applicationContext) }

    val firebaseUser by viewModel.firebaseUser.collectAsState()
    val userSettings by viewModel.userSettings.collectAsState()

    val currentName = remember(userSettings.userName, firebaseUser?.displayName) {
        userSettings.userName.takeIf { it.isNotBlank() && it != "الطالب المثالي" }
            ?: firebaseUser?.displayName?.takeIf { it.isNotBlank() }
            ?: ""
    }
    val currentPhoto = remember(firebaseUser?.photoUrl) {
        firebaseUser?.photoUrl?.toString()?.takeIf { it.isNotBlank() }
    }

    var posts by remember { mutableStateOf<List<FeedPost>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var showComposer by remember { mutableStateOf(false) }
    var openCommentsFor by remember { mutableStateOf<Long?>(null) }
    var comments by remember { mutableStateOf<Map<Long, List<FeedComment>>>(emptyMap()) }
    var reportPost by remember { mutableStateOf<FeedPost?>(null) }
    var blockPost by remember { mutableStateOf<FeedPost?>(null) }
    val myUid = remember { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty() }
    var commentDraft by remember { mutableStateOf("") }

    fun reload() {
        scope.launch {
            isLoading = true
            error = null
            repository.posts()
                .onSuccess { posts = it }
                .onFailure { error = com.hawas.study.dofaati.data.CloudErrorMessages.forThrowable(it) }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    if (showComposer) {
        // مودال على مستوى الشاشة (مش جوه محتوى التطبيق) عشان الشريط السفلي يختفي،
        // زي المرجع بالظبط.
        Dialog(
            onDismissRequest = { showComposer = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            NewPostScreen(
                authorName = currentName,
                authorPhotoUrl = currentPhoto,
                repository = repository,
                onClose = { showComposer = false },
                onPosted = {
                    showComposer = false
                    reload()
                }
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        // هيدر
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // السهم أول عنصر في الصف = أقصى اليمين في RTL، زي المرجع.
            Icon(
                // سهم عادي مش AutoMirrored: في RTL الاتجاه بيتقلب فيبقى ← ،
                // والمرجع سهمه بيشاور يمين → .
                imageVector = Icons.Filled.ArrowForward,
                contentDescription = "رجوع",
                tint = Color(0xFF111111),
                modifier = Modifier
                    .size(26.dp)
                    .clickable { onNavigateBack() }
                    .testTag("btn_afkar_back")
            )
            Text(
                text = "أفكار متعلم",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = Color(0xFF111111),
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(26.dp))
        }

        // شريط الكتابة
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(photoUrl = currentPhoto, size = 44, name = currentName)
            Spacer(modifier = Modifier.width(10.dp))
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(24.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0)),
                modifier = Modifier
                    .weight(1f)
                    .clickable { showComposer = true }
                    .testTag("btn_afkar_compose")
            ) {
                Text(
                    text = if (currentName.isNotBlank()) "بتفكر في إيه يا $currentName؟"
                    else "بتفكر في إيه؟",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 15.sp,
                    color = Color(0xFF6B6B6B),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = "صورة",
                tint = Color(0xFF2E7D32),
                modifier = Modifier
                    .size(28.dp)
                    .clickable { showComposer = true }.semantics { contentDescription = "اكتب منشور" }
            )
        }

        // بانر قناة الواتساب
        Surface(
            color = Color(0xFFE8F5E9),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = Color(0xFF25D366), shape = CircleShape, modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "قناة ذاكري على الواتساب",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color(0xFF1B1B1B)
                    )
                    Text(
                        "كل جديد ونصائح المذاكرة أول بأول",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = Color(0xFF5A5A5A)
                    )
                }
                TextButton(
                    onClick = { Toast.makeText(context, "الرابط هيتفتح من قناة ذاكري.", Toast.LENGTH_SHORT).show() }
                ) {
                    Text(
                        "انضم",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier
                            .background(Color(0xFF25D366), RoundedCornerShape(14.dp))
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }

        error?.let { message ->
            Surface(color = Color(0xFFFFEBEE), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = message,
                        fontFamily = ReadexProFontFamily,
                        fontSize = 13.sp,
                        color = Color(0xFFB71C1C),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { reload() }) {
                        Text(
                            text = "جرّب تاني",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFB71C1C)
                        )
                    }
                }
            }
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color(0xFF5E35B1))
            }
            return@Column
        }

        // الحالة الفاضية تظهر بس لما مفيش خطأ — مش فوق رسالة الفشل
        if (posts.isEmpty() && error == null) {
            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "لسه مفيش منشورات. ابدأ بأول فكرة.",
                    fontFamily = ReadexProFontFamily,
                    color = Color(0xFF6B6B6B)
                )
            }
            return@Column
        }

        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(posts, key = { it.id }) { post ->
                PostCard(
                    post = post,
                    onReport = { reportPost = post },
                    onBlock = { blockPost = post },
                    comments = comments[post.id].orEmpty(),
                    commentsOpen = openCommentsFor == post.id,
                    commentDraft = commentDraft,
                    onDraftChange = { commentDraft = it },
                    onToggleComments = {
                        val opening = openCommentsFor != post.id
                        openCommentsFor = if (opening) post.id else null
                        if (opening) {
                            scope.launch {
                                repository.comments(post.id).onSuccess { list ->
                                    // التعليقات اللي لسه مستنية تأكيد السيرفر تفضل ظاهرة لصاحبها.
                                    val waiting = comments[post.id].orEmpty().filter { it.pending }
                                    comments = comments + (post.id to (list + waiting))
                                }
                            }
                        }
                    },
                    onLike = {
                        scope.launch {
                            repository.toggleLike(post.id).onSuccess { (liked, count) ->
                                posts = posts.map {
                                    if (it.id == post.id) it.copy(liked = liked, likes = count) else it
                                }
                            }
                        }
                    },
                    onSendComment = {
                        val text = commentDraft.trim()
                        if (text.isEmpty()) return@PostCard
                        // إدخال متفائل: التعليق بيظهر لصاحبه فورًا بالـid المؤقت،
                        // وبيتبدّل بردّ السيرفر لما يرجع، وبيتشال لو السيرفر رفض نهائي.
                        val tempId = -System.currentTimeMillis()
                        val optimistic = FeedComment(
                            id = tempId,
                            uid = "",
                            authorName = currentName,
                            text = text,
                            createdAt = System.currentTimeMillis(),
                            pending = true
                        )
                        comments = comments + (post.id to (comments[post.id].orEmpty() + optimistic))
                        posts = posts.map {
                            if (it.id == post.id) it.copy(comments = it.comments + 1) else it
                        }
                        commentDraft = ""
                        scope.launch {
                            repository.addComment(post.id, text, currentName).onSuccess { added ->
                                val current = comments[post.id].orEmpty()
                                comments = comments + (post.id to current.map { if (it.id == tempId) added else it })
                            }.onFailure {
                                comments = comments + (post.id to comments[post.id].orEmpty().filterNot { it.id == tempId })
                                posts = posts.map {
                                    if (it.id == post.id) it.copy(comments = maxOf(0, it.comments - 1)) else it
                                }
                                if (commentDraft.isBlank()) commentDraft = text
                                Toast.makeText(context, CloudErrorMessages.forThrowableOr(it, "تعذر إرسال التعليق."), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        reportPost?.let { target ->
            ReportDialog(
                chatId = "afkar",
                chatName = "أفكار متعلم",
                messageCollection = "publicChat",
                messageId = target.id.toString(),
                messageText = target.text.ifBlank { "منشور" }.take(1000),
                reportedUid = target.uid,
                reportedName = target.authorName,
                reporterUid = myUid,
                reporterName = currentName,
                onDismiss = { reportPost = null }
            )
        }

        blockPost?.let { target ->
            AlertDialog(
                onDismissRequest = { blockPost = null },
                title = { Text("حظر ${target.authorName.ifBlank { "المستخدم" }}") },
                text = { Text("مش هتشوف منشوراته ولا تعليقاته تاني، ومش هيقدر يبعتلك رسالة.") },
                confirmButton = {
                    TextButton(onClick = {
                        val t = target
                        blockPost = null
                        scope.launch {
                            BlocksRepository.block(myUid, t.uid, t.authorName).onSuccess {
                                posts = posts.filterNot { it.uid == t.uid }
                            }
                        }
                    }) { Text("احظر") }
                },
                dismissButton = { TextButton(onClick = { blockPost = null }) { Text("إلغاء") } }
            )
        }
    }
}

@Composable
private fun Avatar(photoUrl: String?, size: Int, name: String = "") {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color(0xFFF2E8D5)),
        contentAlignment = Alignment.Center
    ) {
        if (!photoUrl.isNullOrBlank()) {
            AsyncImage(
                model = photoUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // أول حرف من الاسم في دايرة — زي المرجع، مش أيقونة شخص عامة.
            Text(
                text = name.trim().firstOrNull()?.toString() ?: "؟",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (size * 0.42f).sp,
                color = Color(0xFF7A5C2E)
            )
        }
    }
}

@Composable
private fun PostCard(
    post: FeedPost,
    onReport: () -> Unit,
    onBlock: () -> Unit,
    comments: List<FeedComment>,
    commentsOpen: Boolean,
    commentDraft: String,
    onDraftChange: (String) -> Unit,
    onToggleComments: () -> Unit,
    onLike: () -> Unit,
    onSendComment: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(Color.White)) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        post.authorName.ifBlank { "طالب متعلم" },
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color(0xFF111111)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "من ${relativeTime(post.createdAt)} ·",
                            fontFamily = ReadexProFontFamily,
                            fontSize = 12.sp,
                            color = Color(0xFF6B6B6B)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = null,
                            tint = Color(0xFF6B6B6B),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.testTag("btn_post_menu_${post.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "خيارات المنشور",
                            tint = Color(0xFF6B6B6B),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("إبلاغ عن المنشور", fontFamily = ReadexProFontFamily) },
                            onClick = { menuOpen = false; onReport() }
                        )
                        // زرار الحظر مستخبي لحد ما قواعد `blocks` تتنشر على Firebase.
                        // القواعد المنشورة مش متأكدين إنها مطابقة للفرع، ومش عايزين زرار
                        // بيفشل بصمت. الإبلاغ شغال لأن `reports` وقواعده منشورين.
                        if (BLOCK_UI_ENABLED) {
                            DropdownMenuItem(
                                text = { Text("حظر صاحب المنشور", fontFamily = ReadexProFontFamily) },
                                onClick = { menuOpen = false; onBlock() }
                            )
                        }
                    }
                }
                Avatar(photoUrl = null, size = 44, name = post.authorName)
            }

            if (post.text.isNotBlank()) {
                Text(
                    text = post.text,
                    fontFamily = ReadexProFontFamily,
                    fontSize = 15.sp,
                    color = Color(0xFF111111),
                    modifier = Modifier.padding(top = 10.dp)
                )
            }

            if (post.imageUrl.isNotBlank()) {
                AsyncImage(
                    model = post.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }

            if (post.pending) {
                Text(
                    "منشورك ده مستني مراجعة الإدارة — مش ظاهر لباقي الطلاب.",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFF8D6E63),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (post.likes > 0) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = Color(0xFFE53935),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        post.likes.toString(),
                        fontFamily = ReadexProFontFamily,
                        fontSize = 13.sp,
                        color = Color(0xFF444444)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    when (post.comments) {
                        0 -> ""
                        1 -> "تعليق واحد"
                        2 -> "تعليقين"
                        else -> "${post.comments} تعليقات"
                    },
                    fontFamily = ReadexProFontFamily,
                    fontSize = 13.sp,
                    color = Color(0xFF444444)
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEDEDED)))

        Row(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onLike() }
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (post.liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = if (post.liked) Color(0xFFE53935) else Color(0xFF555555),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    "أعجبني",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 14.sp,
                    color = Color(0xFF333333)
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onToggleComments() }.semantics { contentDescription = "التعليقات" }
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.ChatBubbleOutline,
                    contentDescription = null,
                    tint = Color(0xFF555555),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    "تعليق",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 14.sp,
                    color = Color(0xFF333333)
                )
            }
        }

        if (commentsOpen) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                comments.forEach { comment ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Avatar(photoUrl = null, size = 30, name = comment.authorName)
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(color = Color(0xFFF3F3F3), shape = RoundedCornerShape(14.dp)) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    comment.authorName.ifBlank { "طالب" },
                                    fontFamily = ReadexProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = Color(0xFF111111)
                                )
                                Text(
                                    comment.text,
                                    fontFamily = ReadexProFontFamily,
                                    fontSize = 13.sp,
                                    color = Color(0xFF222222)
                                )
                                if (comment.pending) {
                                    Text(
                                        "تعليقك مستني المراجعة",
                                        fontFamily = ReadexProFontFamily,
                                        fontSize = 11.sp,
                                        color = Color(0xFF8D6E63),
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = commentDraft,
                        onValueChange = onDraftChange,
                        placeholder = { Text("اكتب تعليق...", fontFamily = ReadexProFontFamily, fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(1f).testTag("input_afkar_comment")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = onSendComment) {
                        Text("إرسال", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(8.dp).background(Color(0xFFF2F2F2)))
    }
}

private fun relativeTime(createdAtMillis: Long): String {
    // «من» موجودة أصلًا في نص السطر عند الرسم (`"من ${relativeTime(...)}"`)،
    // فالدالة بترجّع المدة لوحدها: «دقيقة» / «٩ ساعة» — مش «الآن» ومش «من من ...».
    if (createdAtMillis <= 0L) return "دقيقة"
    val diff = (System.currentTimeMillis() - createdAtMillis).coerceAtLeast(0L)
    val minutes = diff / 60_000
    return when {
        minutes < 1 -> "دقيقة"
        minutes < 60 -> "$minutes دقيقة"
        minutes < 60 * 24 -> "${minutes / 60} ساعة"
        else -> "${minutes / (60 * 24)} يوم"
    }
}
