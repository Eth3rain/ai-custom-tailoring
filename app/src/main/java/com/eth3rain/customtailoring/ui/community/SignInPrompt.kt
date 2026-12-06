package com.eth3rain.customtailoring.ui.community

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eth3rain.customtailoring.domain.CommunityAccess
import com.eth3rain.customtailoring.ui.components.LocalSnackbarHostState
import kotlinx.coroutines.launch

/**
 * 本地账户点了只有云端账户才能做的操作（发动态、关注、点赞、评论）时的提示：
 * 底部弹一条说明原因，点「去注册或登录」进入账户页。
 * 返回的是给各个按钮共用的处理函数。
 */
@Composable
fun rememberSignInPrompt(onSignIn: () -> Unit): () -> Unit {
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    return {
        // 连着点了几下时只留最后一条提示
        snackbar.currentSnackbarData?.dismiss()
        scope.launch {
            val result = snackbar.showSnackbar(
                message = CommunityAccess.SIGN_IN_HINT,
                actionLabel = "去注册或登录",
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) onSignIn()
        }
    }
}

/** 页面里常驻的一条提示：本地账户只能浏览社区，右边是「去注册或登录」。 */
@Composable
fun SignInNotice(modifier: Modifier = Modifier, onSignIn: () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text(
                CommunityAccess.SIGN_IN_HINT,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSignIn) { Text("去注册或登录") }
        }
    }
}
