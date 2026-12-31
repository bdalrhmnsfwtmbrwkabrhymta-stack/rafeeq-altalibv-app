package com.example.ui.screens

import com.example.data.prayer.arabicDigits
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.widget.DailyToolsWidgetProvider
import com.example.widget.QuickViewWidgetProvider
import com.example.widget.TodayWidgetProvider
import com.example.widget.TodayTasksWidgetProvider
import com.example.widget.ToolsWidgetProvider
import com.example.widget.WIDGET_TOOLS
import com.example.widget.WidgetData
import java.util.Calendar

private val WidgetPreviewNavy = Color(0xFF0F1B2E)

/**
 * شاشة اختيار ويدجتس الشاشة الرئيسية.
 * كل زرار «ضيف للرئيسية» بينادي نظام أندرويد نفسه (requestPinAppWidget)،
 * فالويدجت بيتحط على الهوم سكرين فعلًا — مش صورة.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppWidgetsScreen(
    viewModel: MainViewModel,
    onBackClick: () -> Unit = {},
    onOpenTools: () -> Unit = {},
    onOpenTasks: () -> Unit = {}
) {
    val context = LocalContext.current
    val userSettings by viewModel.userSettings.collectAsState()
    val tasks by viewModel.tasks.collectAsState()
    val isEnglish = userSettings.appLanguage == "en"

    val now = System.currentTimeMillis()
    val todayStart = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val todayTasks = tasks.filter { task ->
        !task.isArchived && (
            (task.dueDateMillis in todayStart..(todayStart + 86_400_000L)) ||
                (task.dueDateMillis <= 0L && !task.isCompleted)
            )
    }
    val doneToday = todayTasks.count { it.isCompleted }
    val currentTask = tasks
        .filter { !it.isCompleted && it.dueDateMillis > 0L }
        .minByOrNull { kotlin.math.abs(it.dueDateMillis - now) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Text(
                    text = if (isEnglish) "Home screen widgets" else "ويدجتس للشاشة الرئيسية",
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            navigationIcon = {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (isEnglish) "Back" else "رجوع"
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
                navigationIconContentColor = MaterialTheme.colorScheme.onBackground
            )
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = if (isEnglish) {
                        "Pick what suits you and tap \"Add\" — it goes straight onto your phone's home screen."
                    } else {
                        "اختار اللي يناسبك ودوس «ضيف» — هيتحط على شاشة موبايلك على طول."
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ===== أدواتي اليومية =====
            item {
                WidgetCard(
                    title = if (isEnglish) "Daily tools" else "أدواتي اليومية",
                    badge = if (isEnglish) "4×1" else "\u2066٤×١\u2069",
                    subtitle = if (isEnglish) {
                        "Your 4 most-used tools in one tap"
                    } else {
                        "أكتر ٤ أدوات بتستخدمها بضغطة"
                    },
                    preview = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            WIDGET_TOOLS.take(4).forEachIndexed { index, tool ->
                                val colors = listOf(
                                    Color(0xFF2563EB), Color(0xFF4F46E5),
                                    Color(0xFF0891B2), Color(0xFF0EA5E9)
                                )
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .background(colors[index % colors.size], CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.foundation.Image(
                                            painter = androidx.compose.ui.res.painterResource(tool.iconRes),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (isEnglish) tool.labelEn else tool.labelAr,
                                        fontSize = 10.sp,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    },
                    onAdd = {
                        pinWidget(context, DailyToolsWidgetProvider::class.java, isEnglish)
                    },
                    actionLabel = if (isEnglish) "Choose your tools" else "اختار أدواتك",
                    onAction = onOpenTools
                )
            }

            // ===== عرض سريع =====
            item {
                WidgetCard(
                    title = if (isEnglish) "Quick view" else "عرض سريع",
                    badge = if (isEnglish) "2×2" else "\u2066٢×٢\u2069",
                    subtitle = if (isEnglish) {
                        "What's on you now and your progress"
                    } else {
                        "اللي عليك دلوقتي وتقدمك"
                    },
                    preview = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White,
                                modifier = Modifier.width(190.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = arabicDigits("$doneToday/${todayTasks.size}"),
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF0F172A)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isEnglish) "today" else "النهارده",
                                            fontSize = 12.sp,
                                            color = Color(0xFF475569)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = if (isEnglish) "Now" else "دلوقتي",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF2563EB)
                                    )
                                    Text(
                                        text = currentTask?.title ?: if (isEnglish) {
                                            "Nothing scheduled now"
                                        } else {
                                            "مفيش حاجة محددة دلوقتي"
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF0F172A),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    },
                    onAdd = {
                        pinWidget(context, TodayWidgetProvider::class.java, isEnglish)
                    }
                )
            }

            // ===== مهام النهارده =====
            item {
                WidgetCard(
                    title = if (isEnglish) "Today's tasks" else "مهام النهارده",
                    badge = if (isEnglish) "4×3" else "\u2066٤×٣\u2069",
                    subtitle = if (isEnglish) {
                        "Your real tasks with a tap to tick them"
                    } else {
                        "مهامك الحقيقية بعلامة إتمام بضغطة"
                    },
                    preview = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White,
                                modifier = Modifier.width(230.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (isEnglish) "Today's tasks" else "مهام النهارده",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF0F172A),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (todayTasks.isEmpty()) "" else arabicDigits("$doneToday/${todayTasks.size}"),
                                            fontSize = 11.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    if (todayTasks.isEmpty()) {
                                        Text(
                                            text = if (isEnglish) {
                                                "No tasks today — add one"
                                            } else {
                                                "مفيش مهام النهارده — ضيف مهمة"
                                            },
                                            fontSize = 12.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    } else {
                                        todayTasks.take(3).forEach { task ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(14.dp)
                                                        .border(
                                                            1.5.dp,
                                                            if (task.isCompleted) Color(0xFF2563EB) else Color(0xFF94A3B8),
                                                            CircleShape
                                                        )
                                                        .background(
                                                            if (task.isCompleted) Color(0xFF2563EB) else Color.Transparent,
                                                            CircleShape
                                                        )
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = task.title,
                                                    fontSize = 12.sp,
                                                    color = Color(0xFF0F172A),
                                                    maxLines = 1,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (isEnglish) "+ Add a task" else "+ ضيف مهمة",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF2563EB)
                                    )
                                }
                            }
                        }
                    },
                    onAdd = {
                        pinWidget(context, TodayTasksWidgetProvider::class.java, isEnglish)
                    },
                    actionLabel = if (isEnglish) "Open tasks" else "افتح المهام",
                    onAction = onOpenTasks
                )
            }

            // ===== الأدوات الأربعة الأساسية =====
            item {
                WidgetCard(
                    title = if (isEnglish) "Tools row" else "صف الأدوات",
                    badge = if (isEnglish) "4×1" else "\u2066٤×١\u2069",
                    subtitle = if (isEnglish) {
                        "Focus, ask Fahim, record a lecture, photo & explain"
                    } else {
                        "ركز، اسأل فهيم، فرع محاضرة، صور واشرح"
                    },
                    preview = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            WIDGET_TOOLS.take(4).forEach { tool ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    androidx.compose.foundation.Image(
                                        painter = androidx.compose.ui.res.painterResource(tool.iconRes),
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (isEnglish) tool.labelEn else tool.labelAr,
                                        fontSize = 10.sp,
                                        color = Color(0xFFE2E8F0)
                                    )
                                }
                            }
                        }
                    },
                    onAdd = {
                        pinWidget(context, ToolsWidgetProvider::class.java, isEnglish)
                    }
                )
            }

            item { Spacer(modifier = Modifier.height(18.dp)) }
        }
    }
}

@Composable
private fun WidgetCard(
    title: String,
    badge: String,
    subtitle: String,
    preview: @Composable () -> Unit,
    onAdd: () -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WidgetPreviewNavy, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                preview()
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = badge,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Ltr),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onAdd,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "ضيف للرئيسية", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (actionLabel != null && onAction != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onAction)
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = actionLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

/** بينادي نظام أندرويد يضيف الويدجت على الهوم سكرين فعلًا. */
private fun pinWidget(context: Context, providerClass: Class<*>, isEnglish: Boolean) {
    val manager = AppWidgetManager.getInstance(context)
    val component = ComponentName(context, providerClass)
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.isRequestPinAppWidgetSupported
    if (supported) {
        val ok = manager.requestPinAppWidget(component, null, null)
        if (!ok) {
            openWidgetPicker(context, manager)
        }
    } else {
        openWidgetPicker(context, manager)
        Toast.makeText(
            context,
            if (isEnglish) {
                "Your launcher doesn't support direct adding — pick the widget from the list"
            } else {
                "اللانشر بتاعك مش بيدعم الإضافة المباشرة — اختار الويدجت من القائمة"
            },
            Toast.LENGTH_LONG
        ).show()
    }
}

private fun openWidgetPicker(context: Context, manager: AppWidgetManager) {
    runCatching {
        // AppWidgetHost هو اللي بيملك تخصيص الـid، مش AppWidgetManager.
        val newId = android.appwidget.AppWidgetHost(context, 1026).allocateAppWidgetId()
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, newId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
