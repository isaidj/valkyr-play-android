package com.opencloudgaming.opennow

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * Profile pictures shared by every Valkyr Duo client (web, desktop, Android).
 * Generated from valkyr-duo-relay/assets/duo-avatars.json: ids are the wire protocol, positions are not.
 */
internal object ValkyrDuoAvatars {
    const val CELL = 128
    const val COLS = 8
    val ids: List<String> = listOf(
        "gato-1",
        "gato-2",
        "gato-3",
        "gato-4",
        "zorro-1",
        "zorro-2",
        "zorro-3",
        "zorro-4",
        "oso-1",
        "oso-2",
        "oso-3",
        "oso-4",
        "conejo-1",
        "conejo-2",
        "conejo-3",
        "conejo-4",
        "valkiria-1",
        "valkiria-2",
        "valkiria-3",
        "valkiria-4",
        "ninja-1",
        "ninja-2",
        "ninja-3",
        "ninja-4",
        "robot-1",
        "robot-2",
        "robot-3",
        "robot-4",
        "mago-1",
        "mago-2",
        "mago-3",
        "mago-4",
        "astronauta-1",
        "astronauta-2",
        "astronauta-3",
        "astronauta-4",
        "pirata-1",
        "pirata-2",
        "pirata-3",
        "pirata-4",
        "criatura-1",
        "criatura-2",
        "criatura-3",
        "criatura-4",
        "gamer-1",
        "gamer-2",
        "gamer-3",
        "gamer-4",
    )

    fun indexOf(id: String?): Int = if (id.isNullOrEmpty()) -1 else ids.indexOf(id)
    fun randomId(): String = ids.random()

    @Volatile private var atlas: ImageBitmap? = null

    fun atlas(context: Context): ImageBitmap? = atlas ?: synchronized(this) {
        atlas ?: runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.valkyr_duo_avatars)?.asImageBitmap()
        }.getOrNull().also { atlas = it }
    }
}

/** Remembers the own profile picture; the first time picks one at random so nobody starts blank. */
internal object ValkyrDuoAvatarStore {
    private const val PREFS = "valkyr_duo_profile"
    private const val KEY = "avatar"

    fun load(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY, null)
        if (ValkyrDuoAvatars.indexOf(saved) >= 0) return saved!!
        val fresh = ValkyrDuoAvatars.randomId()
        prefs.edit().putString(KEY, fresh).apply()
        return fresh
    }

    fun save(context: Context, id: String) {
        val clean = ValkyrDuoProtocol.sanitizeAvatarId(id)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, clean).apply()
    }
}

/** Round picture cut from the atlas; unknown ids show the first letter of [fallbackName]. */
@Composable
internal fun DuoAvatar(
    avatarId: String?,
    fallbackName: String,
    size: Dp,
    modifier: Modifier = Modifier,
    ringColor: Color = Color(0x33FFFFFF),
    ringWidth: Dp = 2.dp,
) {
    val context = LocalContext.current
    val index = ValkyrDuoAvatars.indexOf(avatarId)
    val atlas = remember(context) { ValkyrDuoAvatars.atlas(context) }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (index < 0 || atlas == null) Color(0xFF2A3248) else Color.Transparent)
            .border(ringWidth, ringColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (index >= 0 && atlas != null) {
            Canvas(Modifier.fillMaxSize().padding(ringWidth).clip(CircleShape)) {
                drawImage(
                    image = atlas,
                    srcOffset = IntOffset((index % ValkyrDuoAvatars.COLS) * ValkyrDuoAvatars.CELL, (index / ValkyrDuoAvatars.COLS) * ValkyrDuoAvatars.CELL),
                    srcSize = IntSize(ValkyrDuoAvatars.CELL, ValkyrDuoAvatars.CELL),
                    dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt()),
                    filterQuality = FilterQuality.High,
                )
            }
        } else {
            Text(
                text = fallbackName.trim().take(1).uppercase().ifEmpty { "?" },
                color = Color.White,
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.42f).sp,
            )
        }
    }
}

@Composable
internal fun DuoAvatarPickerDialog(
    selectedId: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF121729))
                .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(22.dp))
                .padding(16.dp),
        ) {
            Text(
                text = "Elige tu foto",
                color = Color.White,
                fontWeight = FontWeight.Black,
                fontSize = 20.sp,
                modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
            )
            val start = ValkyrDuoAvatars.indexOf(selectedId).coerceAtLeast(0)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 72.dp),
                state = rememberLazyGridState(initialFirstVisibleItemIndex = start),
            ) {
                items(ValkyrDuoAvatars.ids, key = { it }) { id ->
                    val chosen = id == selectedId
                    Box(
                        modifier = Modifier
                            .padding(6.dp)
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onPick(id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        DuoAvatar(
                            avatarId = id,
                            fallbackName = id,
                            size = 64.dp,
                            ringColor = if (chosen) Color(0xFFFFB020) else Color.Transparent,
                            ringWidth = if (chosen) 3.dp else 0.dp,
                        )
                    }
                }
            }
        }
    }
}
