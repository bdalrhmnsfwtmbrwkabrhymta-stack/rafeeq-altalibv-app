package com.hawas.study.dofaati.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ReadexProFontFamily
import com.hawas.study.dofaati.DofaatiViewModel
import com.hawas.study.dofaati.models.DofaatiBatch
import com.hawas.study.dofaati.models.UploadPermissionMode
import com.hawas.study.dofaati.ui.theme.DofaatiAdaptiveScreenContainer
import com.hawas.study.dofaati.ui.theme.DofaatiCard
import com.hawas.study.dofaati.ui.theme.DofaatiColors
import com.hawas.study.dofaati.ui.theme.DofaatiLtrText
import com.hawas.study.dofaati.ui.theme.DofaatiRoyalBlueHeader
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateBatchScreen(viewModel: DofaatiViewModel) {
    val context = LocalContext.current
    val logoPalette = remember {
        listOf(
            0xFF1A6FE3L,
            0xFF0F172AL,
            0xFF10B981L,
            0xFFF97316L,
            0xFF8B5CF6L,
            0xFFDC2626L
        )
    }
    var colorIndex by remember { mutableIntStateOf(0) }
    var batchName by remember { mutableStateOf("") }
    var newSubjectText by remember { mutableStateOf("") }
    val subjects = remember { mutableStateListOf<String>() }
    // الافتراضي «أي عضو»: دفعة أصلها شات طلبة بيرفعوا فيه تسجيلات وملفات وصور.
    // لما الافتراضي كان «أنا بس» كل أزرار الرفع عند الطالب كانت بتتقفل والسيرفر
    // بيرفضهم، فالدفعة تبقى بلا معنى. الإعداد نفسه لسه موجود زي ما هو.
    var uploadPermission by remember { mutableStateOf(UploadPermissionMode.ANY_MEMBER) }
    var batchImageBase64 by remember { mutableStateOf("") }
    val imageScope = rememberCoroutineScope()
    var cropSource by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val batchImagePicker = com.example.studytools.files.rememberSingleImagePickerWithFallback { uri: Uri? ->
        if (uri != null) {
            imageScope.launch {
                val decoded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    decodeImageForCrop(context, uri)
                }
                if (decoded != null) {
                    cropSource = decoded
                } else {
                    Toast.makeText(context, "تعذر فتح الصورة، جرّب صورة تانية", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    var requireApproval by remember { mutableStateOf(true) }
    var createdBatchDialog by remember { mutableStateOf<DofaatiBatch?>(null) }
    var stageName by remember { mutableStateOf("") }
    var cloudNotice by remember { mutableStateOf<String?>(null) }

    val logoColor = Color(logoPalette[colorIndex])
    val displayChar = batchName.trim().firstOrNull()?.toString() ?: "د"

    val submitBatch = submit@{
        if (!viewModel.cloudSignedIn) {
            // الدفعات بقت مشتركة على السيرفر، فمن غير تسجيل دخول مفيش دفعة تتعمل.
            cloudNotice = "إنشاء الدفعة محتاج تسجيل دخول بحساب Google، عشان الدفعة تبقى مشتركة مع طلابك. سجّل دخولك الأول وبعدين اعمل الدفعة."
            // البانر فوق القايمة، والمستخدم واقف عند الزرار تحت — من غير
            // التوست ده الضغطة بتبان كأنها ماعملتش حاجة خالص.
            Toast.makeText(context, cloudNotice, Toast.LENGTH_LONG).show()
            return@submit
        }
        cloudNotice = null
        val pendingSubject = newSubjectText.trim()
        if (pendingSubject.isNotEmpty() && !subjects.contains(pendingSubject)) {
            subjects.add(pendingSubject)
            newSubjectText = ""
        }
        viewModel.createBatchCloud(
            batchName = batchName,
            logoColorHex = logoPalette[colorIndex],
            subjectNames = subjects.toList(),
            uploadPermission = uploadPermission,
            requireApproval = requireApproval,
            stage = stageName,
            gradeYear = stageName,
            imageBase64 = batchImageBase64,
            onResult = { ok, err, created ->
                if (ok && created != null) {
                    if (stageName.isNotBlank()) {
                        context.getSharedPreferences("dofaati_batch_meta", android.content.Context.MODE_PRIVATE)
                            .edit()
                            .putString("stage_" + created.id, stageName)
                            .apply()
                    }
                    createdBatchDialog = created
                } else {
                    android.widget.Toast.makeText(
                        context,
                        err ?: "مش قادر أعمل الدفعة دلوقتي. جرّب تاني.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DofaatiColors.Background)
            .testTag("create_batch_screen")
    ) {
        DofaatiRoyalBlueHeader(
            title = "دفعة جديدة",
            onNavigateBack = { viewModel.navigateBack() },
            testTag = "create_batch_header"
        )

        DofaatiAdaptiveScreenContainer(
            modifier = Modifier.weight(1f),
            useSafeDrawing = false,
            landscapeLeftWeight = 0.42f,
            portraitContent = {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    // ١٦ + ارتفاع شريط التنقّل: زر «اعمل الدفعة» كان آخر عنصر
                    // والقائمة بتخلص عند حرف الشاشة، فالزر كان نصّه تحت شريط
                    // التنقّل — الضغط على نصّه بيروح للشريط (رجوع) والدفعة
                    // مبتتعملش. شوف qa-batches/03_create_no_success.png.
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 16.dp,
                        bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    cloudNotice?.let { noticeText ->
                        item {
                            androidx.compose.material3.Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Color(0xFFFDECEC),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("create_batch_signin_notice")
                            ) {
                                Text(
                                    text = noticeText,
                                    fontFamily = ReadexProFontFamily,
                                    fontSize = 13.sp,
                                    color = Color(0xFFB42318),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                    item {
                        BatchImageBanner(
                            imageBase64 = batchImageBase64,
                            onPick = { batchImagePicker() },
                            onClear = { batchImageBase64 = "" }
                        )
                    }
                    item {
                        BatchLogoPickerSection(
                            logoColor = logoColor,
                            displayChar = displayChar,
                            onCycleColor = { colorIndex = (colorIndex + 1) % logoPalette.size }
                        )
                    }
                    item {
                        BatchNameAndSubjectsSection(
                            batchName = batchName,
                            onBatchNameChange = { batchName = it },
                            subjects = subjects,
                            newSubjectText = newSubjectText,
                            onNewSubjectChange = { newSubjectText = it },
                            onAddSubject = {
                                val trimmed = newSubjectText.trim()
                                if (trimmed.isNotEmpty() && !subjects.contains(trimmed)) {
                                    subjects.add(trimmed)
                                    newSubjectText = ""
                                }
                            },
                            onRemoveSubject = { s -> subjects.remove(s) }
                        )
                    }
                    item {
                        BatchStageSection(
                            selected = stageName,
                            onSelect = { stageName = it }
                        )
                    }
                    item {
                        BatchPermissionsSection(
                            uploadPermission = uploadPermission,
                            onPermissionChange = { uploadPermission = it },
                            requireApproval = requireApproval,
                            onRequireApprovalChange = { requireApproval = it }
                        )
                    }
                    item {
                        Button(
                            onClick = submitBatch,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("btn_submit_create_batch")
                        ) {
                            Text(
                                text = "اعمل الدفعة",
                                fontFamily = ReadexProFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                        }
                    }
                }
            },
            landscapeLeftPane = {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    BatchLogoPickerSection(
                        logoColor = logoColor,
                        displayChar = displayChar,
                        onCycleColor = { colorIndex = (colorIndex + 1) % logoPalette.size }
                    )
                    Button(
                        onClick = submitBatch,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text("اعمل الدفعة", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
                    }
                }
            },
            landscapeRightPane = {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        BatchNameAndSubjectsSection(
                            batchName = batchName,
                            onBatchNameChange = { batchName = it },
                            subjects = subjects,
                            newSubjectText = newSubjectText,
                            onNewSubjectChange = { newSubjectText = it },
                            onAddSubject = {
                                val trimmed = newSubjectText.trim()
                                if (trimmed.isNotEmpty() && !subjects.contains(trimmed)) {
                                    subjects.add(trimmed)
                                    newSubjectText = ""
                                }
                            },
                            onRemoveSubject = { s -> subjects.remove(s) }
                        )
                    }
                    item {
                        BatchPermissionsSection(
                            uploadPermission = uploadPermission,
                            onPermissionChange = { uploadPermission = it },
                            requireApproval = requireApproval,
                            onRequireApprovalChange = { requireApproval = it }
                        )
                    }
                }
            }
        )
    }

    cropSource?.let { source ->
        BatchImageCropDialog(
            bitmap = source,
            onCancel = { cropSource = null },
            onCropped = { cropped ->
                batchImageBase64 = encodeBatchBanner(cropped)
                cropSource = null
                Toast.makeText(context, "تم تجهيز صورة الدفعة", Toast.LENGTH_SHORT).show()
            }
        )
    }

    createdBatchDialog?.let { created ->
        AlertDialog(
            onDismissRequest = {
                createdBatchDialog = null
                viewModel.navigateBack()
            },
            containerColor = Color.White,
            title = {
                Text(
                    text = "تم إنشاء الدفعة بنجاح",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = DofaatiColors.NavyInk
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = created.name,
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = DofaatiColors.NavyInk
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = DofaatiColors.RoyalBlueSoft,
                        border = BorderStroke(1.5.dp, DofaatiColors.RoyalBlueTint)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("كود الدفعة", fontFamily = ReadexProFontFamily, fontSize = 12.sp, color = DofaatiColors.SlateMuted)
                            Spacer(modifier = Modifier.height(4.dp))
                            DofaatiLtrText(
                                text = created.code,
                                fontSize = 24.sp,
                                color = DofaatiColors.RoyalBlue,
                                modifier = Modifier.testTag("created_batch_code_text")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("batch_code", created.code))
                                Toast.makeText(context, "تم نسخ الكود ${created.code}", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("نسخ", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp)
                        }

                        Button(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "انضم لدفعة «${created.name}» في تطبيق متعلم عبر الكود: ${created.code}"
                                    )
                                }
                                runCatching { context.startActivity(Intent.createChooser(shareIntent, "مشاركة كود الدفعة")) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.EmeraldGreen),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("مشاركة", fontFamily = ReadexProFontFamily, fontSize = 12.5.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        createdBatchDialog = null
                        viewModel.navigateBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue)
                ) {
                    Text("فتح الدفعة", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun BatchLogoPickerSection(
    logoColor: Color,
    displayChar: String,
    onCycleColor: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(logoColor)
                .clickable { onCycleColor() }
                .testTag("batch_logo_circle"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = displayChar,
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 36.sp,
                color = Color.White
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CloudUpload,
                    contentDescription = "تغيير الشعار",
                    tint = DofaatiColors.RoyalBlue,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Text(
            text = "دوس على الشعار تغيّر لونه",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.5.sp,
            color = DofaatiColors.SlateMuted
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchNameAndSubjectsSection(
    batchName: String,
    onBatchNameChange: (String) -> Unit,
    subjects: List<String>,
    newSubjectText: String,
    onNewSubjectChange: (String) -> Unit,
    onAddSubject: () -> Unit,
    onRemoveSubject: (String) -> Unit
) {
    DofaatiCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = batchName,
                onValueChange = onBatchNameChange,
                label = { Text("اسم الدفعة", fontFamily = ReadexProFontFamily) },
                placeholder = { Text("اكتب اسم دفعتك أو شعبتك...", fontFamily = ReadexProFontFamily) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = DofaatiColors.RoyalBlue,
                    unfocusedBorderColor = DofaatiColors.Border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("batch_name_input")
            )

            Text(
                text = "المواد الدراسية (${subjects.size}):",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = DofaatiColors.NavyInk
            )

            if (subjects.isEmpty()) {
                Text(
                    text = "أضف المواد الخاصة بدفعتك بالأسفل.",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = DofaatiColors.SlateMuted
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    subjects.forEach { subject ->
                        InputChip(
                            selected = true,
                            onClick = { onRemoveSubject(subject) },
                            label = { Text(subject, fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Medium) },
                            trailingIcon = {
                                Icon(Icons.Default.Close, contentDescription = "حذف $subject", modifier = Modifier.size(16.dp))
                            },
                            colors = InputChipDefaults.inputChipColors(
                                selectedContainerColor = DofaatiColors.RoyalBlueSoft,
                                selectedLabelColor = DofaatiColors.RoyalBlueDark
                            )
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newSubjectText,
                    onValueChange = onNewSubjectChange,
                    placeholder = { Text("أضف مادة...", fontFamily = ReadexProFontFamily, fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).testTag("create_batch_subject_input")
                )
                FilledIconButton(
                    onClick = onAddSubject,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = DofaatiColors.RoyalBlue),
                    modifier = Modifier.size(48.dp).testTag("btn_add_subject_chip")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "إضافة مادة")
                }
            }
        }
    }
}

@Composable
private fun BatchPermissionsSection(
    uploadPermission: UploadPermissionMode,
    onPermissionChange: (UploadPermissionMode) -> Unit,
    requireApproval: Boolean,
    onRequireApprovalChange: (Boolean) -> Unit
) {
    DofaatiCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "صلاحية رفع الملفات والريكوردات:",
                fontFamily = ReadexProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = DofaatiColors.NavyInk
            )
            // الإعداد ده للرفع والتسجيل بس — لازم يبقى مكتوب، وإلا المشرف يفتكر
            // إنه بيقفل الكلام على الطلبة.
            Text(
                text = "الرسائل النصية متاحة لكل الأعضاء.",
                fontFamily = ReadexProFontFamily,
                fontSize = 12.sp,
                color = DofaatiColors.SlateMuted
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UploadPermissionMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPermissionChange(mode) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("perm_radio_${mode.name}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = uploadPermission == mode,
                            onClick = { onPermissionChange(mode) },
                            colors = RadioButtonDefaults.colors(selectedColor = DofaatiColors.RoyalBlue)
                        )
                        Text(
                            text = mode.labelAr,
                            fontFamily = ReadexProFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = DofaatiColors.NavyInk
                        )
                    }
                }
            }

            HorizontalDivider(color = DofaatiColors.BorderSoft)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "الدخول بموافقتي",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = DofaatiColors.NavyInk
                    )
                    Text(
                        text = "أي عضو يطلب الانضمام وتوافق عليه أولًا",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 12.sp,
                        color = DofaatiColors.SlateMuted
                    )
                    // نص صريح لحالة المفتاح: في العربية المقبض بيتحرك شمال لما
                    // يكون شغّال، فناس كتير بتقراه مقفول وهو شغّال.
                    Text(
                        text = if (requireApproval) "مفعّل: مطلوب موافقتك قبل الدخول" else "مقفول: اللي عنده الكود يدخل على طول",
                        fontFamily = ReadexProFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (requireApproval) DofaatiColors.RoyalBlue else DofaatiColors.SlateMuted,
                        modifier = Modifier.testTag("require_approval_state")
                    )
                }
                Switch(
                    checked = requireApproval,
                    onCheckedChange = onRequireApprovalChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = DofaatiColors.RoyalBlue
                    ),
                    modifier = Modifier.testTag("switch_require_approval")
                )
            }
        }
    }
}

private val batchStages = listOf("جامعة", "ثانوي", "بكالوريا", "إعدادي", "تجاري", "تمريض", "فني", "أزهر")

@Composable
private fun BatchStageSection(selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "الدفعة دي لإنهي مرحلة؟",
            fontFamily = ReadexProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = DofaatiColors.NavyInk
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            batchStages.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { stage ->
                        val isSelected = stage == selected
                        Surface(
                            onClick = { onSelect(stage) },
                            shape = RoundedCornerShape(999.dp),
                            color = if (isSelected) DofaatiColors.EmeraldGreen else Color.White,
                            border = BorderStroke(1.dp, if (isSelected) DofaatiColors.EmeraldGreen else DofaatiColors.BorderSoft),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_stage_" + stage)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stage,
                                    fontFamily = ReadexProFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (isSelected) Color.White else DofaatiColors.NavyInk
                                )
                            }
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** بانر صورة الدفعة في أعلى الشاشة: بيختار صورة، بتتفتح في شاشة قص، وبعدها بتظهر فوق. */
@Composable
private fun BatchImageBanner(
    imageBase64: String,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    val bitmap = remember(imageBase64) {
        runCatching {
            if (imageBase64.isBlank()) null else {
                val bytes = android.util.Base64.decode(imageBase64, android.util.Base64.DEFAULT)
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }
    if (bitmap == null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(DofaatiColors.RoyalBlueSoft)
                .clickable { onPick() }
                .testTag("pick_batch_image")
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.CloudUpload,
                    contentDescription = null,
                    tint = DofaatiColors.RoyalBlue,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "صورة الدفعة",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = DofaatiColors.NavyInk
                )
                Text(
                    text = "اختار صورة من المعرض — هتقصها وتظبطها قبل ما تتحفظ",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 11.5.sp,
                    color = DofaatiColors.SlateMuted
                )
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.Black)
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "صورة الدفعة",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("batch_image_banner")
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier
                        .clickable { onPick() }
                        .testTag("pick_batch_image")
                ) {
                    Text(
                        text = "تغيير",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = DofaatiColors.RoyalBlueDark,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier
                        .clickable { onClear() }
                        .testTag("clear_batch_image")
                ) {
                    Text(
                        text = "حذف",
                        fontFamily = ReadexProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = Color(0xFFB91C1C),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

/** قص الصورة: تزويم وتصغير وسحب، والإطار اللي في النص هو اللي بيتقص. */
@Composable
private fun BatchImageCropDialog(
    bitmap: android.graphics.Bitmap,
    onCancel: () -> Unit,
    onCropped: (android.graphics.Bitmap) -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var boxW by remember { mutableIntStateOf(0) }
    var boxH by remember { mutableIntStateOf(0) }

    Dialog(onDismissRequest = onCancel) {
        Surface(shape = RoundedCornerShape(26.dp), color = Color.White) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "ظبط صورة الدفعة",
                    fontFamily = ReadexProFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = DofaatiColors.NavyInk,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "زوّم بإصبعين واسحب عشان تحدد الجزء اللي عايزه.",
                    fontFamily = ReadexProFontFamily,
                    fontSize = 12.sp,
                    color = DofaatiColors.SlateMuted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black)
                        .onSizeChanged { size ->
                            boxW = size.width
                            boxH = size.height
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 6f)
                                offset += pan
                            }
                        }
                        .testTag("batch_image_crop_box")
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                            .border(2.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(14.dp))
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                        Text("إلغاء", fontFamily = ReadexProFontFamily)
                    }
                    Button(
                        onClick = {
                            val bw = bitmap.width.toFloat()
                            val bh = bitmap.height.toFloat()
                            if (boxW <= 0 || boxH <= 0) {
                                onCancel()
                            } else {
                                val baseScale = maxOf(boxW / bw, boxH / bh)
                                val eff = baseScale * scale
                                val visW = (boxW / eff).toInt().coerceIn(1, bitmap.width)
                                val visH = (boxH / eff).toInt().coerceIn(1, bitmap.height)
                                val centerX = bw / 2f - offset.x / eff
                                val centerY = bh / 2f - offset.y / eff
                                val left = (centerX - visW / 2f).toInt().coerceIn(0, bitmap.width - visW)
                                val top = (centerY - visH / 2f).toInt().coerceIn(0, bitmap.height - visH)
                                val cropped = runCatching {
                                    android.graphics.Bitmap.createBitmap(bitmap, left, top, visW, visH)
                                }.getOrNull()
                                if (cropped == null) onCancel() else onCropped(cropped)
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("batch_image_crop_confirm"),
                        colors = ButtonDefaults.buttonColors(containerColor = DofaatiColors.RoyalBlue)
                    ) {
                        Text("قص", fontFamily = ReadexProFontFamily, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * تحويل صورة مقصوصة لـbase64 بحجم مناسب لمستند الدفعة.
 *
 * القاعدة في Firestore بترفض أي imageBase64 أكبر من ٧٠٠,٠٠٠ حرف بـPERMISSION_DENIED
 * (وده اللي المستخدم شافه وهو بيعمل صورة للدفعة). فبنضغط لحد ما ندخل تحت الحد
 * بهامش أمان — بالجودة الأول، وبعدين بالمقاس.
 */
private fun encodeBatchBanner(bitmap: android.graphics.Bitmap): String {
    val limit = 640_000 // ≈٤٨٠ كيلوبايت بعد الـbase64 (هامش تحت حد ٧٠٠ ألف حرف)
    var maxWidth = 1000
    var quality = 78
    while (true) {
        val scaled = if (bitmap.width > maxWidth) {
            android.graphics.Bitmap.createScaledBitmap(
                bitmap,
                maxWidth,
                (bitmap.height * maxWidth / bitmap.width).coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val out = java.io.ByteArrayOutputStream()
        scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, out)
        val encoded = android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        if (encoded.length <= limit) return encoded
        if (quality > 50) quality -= 10 else maxWidth = (maxWidth * 3) / 4
        if (maxWidth < 200) {
            maxWidth = 200
            quality = 50
        }
    }
}

/** فك الصورة من الـURI مع تصغير مبدئي عشان شاشة القص تبقى سريعة. */
private fun decodeImageForCrop(context: Context, uri: Uri): android.graphics.Bitmap? = runCatching {
    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { input ->
        android.graphics.BitmapFactory.decodeStream(input, null, opts)
    }
    var sample = 1
    while (opts.outWidth / sample > 2400) sample *= 2
    val decodeOpts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    context.contentResolver.openInputStream(uri)?.use { input ->
        android.graphics.BitmapFactory.decodeStream(input, null, decodeOpts)
    }
}.getOrNull()

