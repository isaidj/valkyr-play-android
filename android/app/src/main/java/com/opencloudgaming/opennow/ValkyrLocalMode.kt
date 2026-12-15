package com.opencloudgaming.opennow

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Valkyr Play "Modo sin sesión": the app without a GeForce NOW account. Settings (and the in-app
 * updater inside them) work normally; signing in or joining a Valkyr Duo is one tap away.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ValkyrLocalModeScreen(state: OpenNowUiState, viewModel: OpenNowViewModel) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .background(Color(0xFF161B2E), RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(Color(0xFFFFD166), CircleShape))
                Spacer(Modifier.width(8.dp))
                Text("Modo sin sesión", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }
            Text(
                "Puedes ajustar la app, buscar actualizaciones y unirte a un Valkyr Duo como invitado. Para jugar tus juegos, inicia sesión.",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = viewModel::leaveLocalModeToSignIn,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0B0E17)),
                ) { Text("Iniciar sesión", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = { viewModel.openValkyrDuoGuest() },
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                ) {
                    Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Unirse a Valkyr Duo", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Box(Modifier.weight(1f)) {
            SettingsScreen(
                state = state,
                viewModel = viewModel,
                tvProfile = state.androidTvProfile,
                searchRequested = false,
                searchQuery = "",
                backRequestToken = 0,
                onSearchQueryChange = {},
                onDetailRouteChange = {},
            )
        }
    }
}
