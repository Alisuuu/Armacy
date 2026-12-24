package com.rk.components

import android.annotation.SuppressLint
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rk.components.compose.preferences.base.PreferenceGroup
import com.rk.theme.OmarchyTokens
import com.rk.theme.onWarningSurface
import com.rk.theme.warningSurface

@SuppressLint("RestrictedApi")
@Composable
fun InfoBlock(
    modifier: Modifier = Modifier,
    text: String,
    icon: @Composable (() -> Unit)? = null,
    shape: Shape = OmarchyTokens.WindowShape,
    warning: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    PreferenceGroup(modifier = modifier) {
        Surface(
            modifier =
                Modifier.semantics { role = Role.Button }
                    .padding(horizontal = 16.dp)
                    .clickable(enabled = onClick != null, onClick = { onClick?.invoke() })
                    .fillMaxWidth(),
            shape = shape,
            color = if (warning) MaterialTheme.colorScheme.warningSurface else OmarchyTokens.WindowBg,
            border = OmarchyTokens.SubtleBorder,
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) { icon() }
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (warning) MaterialTheme.colorScheme.onWarningSurface else Color.Unspecified,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
    }
}
