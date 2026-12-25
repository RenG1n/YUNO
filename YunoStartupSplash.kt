// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yuno.R

@Composable
fun YunoStartupSplash() {
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0D0D11)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.yuno_brand_mark),
            contentDescription = "YUNO",
            modifier = Modifier.size(112.dp),
            contentScale = ContentScale.Fit
        )
        Spacer(Modifier.height(34.dp))
        LinearProgressIndicator(
            modifier = Modifier.width(216.dp).height(4.dp),
            color = Color(0xFFB34CFF),
            trackColor = Color(0xFF302638)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "modded by RenG1n",
            color = Color(0xFF77717F),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.35.sp
        )
    }
}
