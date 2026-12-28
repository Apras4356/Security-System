package com.securitysystem.v2.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.securitysystem.v2.data.model.TransportMode
import com.securitysystem.v2.ui.theme.LocalNordicColors

@Composable
fun NordicCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalNordicColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(c.surface, RoundedCornerShape(12.dp))
            .border(1.dp, c.border, RoundedCornerShape(12.dp))
            .padding(14.dp),
        content = content
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val c = LocalNordicColors.current
    Text(
        text = text.uppercase(),
        color = c.muted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = modifier
    )
}

@Composable
fun StatusBadge(
    text: String,
    fg: Color,
    bg: Color,
    border: Color,
    dotColor: Color? = null
) {
    Row(
        modifier = Modifier
            .background(bg, RoundedCornerShape(999.dp))
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(dotColor, CircleShape)
            )
        }
        Text(
            text = text,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun TransportBadge(transport: TransportMode) {
    val c = LocalNordicColors.current
    when (transport) {
        TransportMode.LAN -> StatusBadge("LAN", c.greenInk, c.greenBg, c.greenBorder, c.green)
        TransportMode.CLOUD -> StatusBadge("CLOUD", c.amberInk, c.amberBg, c.amberBorder, c.amber)
        TransportMode.OFFLINE -> StatusBadge("OFFLINE", c.muted, c.surfaceSubtle, c.border, c.dim)
    }
}

@Composable
fun KpiTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    sub: String? = null
) {
    val c = LocalNordicColors.current
    Column(
        modifier = modifier
            .background(c.surface, RoundedCornerShape(10.dp))
            .border(1.dp, c.border, RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        Text(text = label, color = c.muted, fontSize = 11.sp, maxLines = 1)
        Text(
            text = value,
            color = valueColor ?: c.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(top = 4.dp),
            maxLines = 1
        )
        if (!sub.isNullOrBlank()) {
            Text(text = sub, color = c.dim, fontSize = 10.sp, maxLines = 1)
        }
    }
}
