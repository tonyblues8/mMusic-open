package cn.mmusic.app.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.ApiConfig

/**
 * API 服务器配置（R-184）：首次启动强制填写，之后在「我的 → API 服务器」里可修改。
 */
@Composable
fun ApiSetupScreen(
    firstRun: Boolean,
    onSaved: () -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    var input by remember { mutableStateOf(ApiConfig.baseUrl) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(60.dp))
        Text("API 服务器", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            if (firstRun) {
                "首次使用需要填写网易云 API 服务地址（含端口），之后可在「我的 → API 服务器」修改。"
            } else {
                "修改后立即生效，下次请求会用新地址。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = input,
            onValueChange = { input = it; error = null },
            label = { Text("服务器地址") },
            placeholder = { Text("https://你的域名:21216") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                val normalized = ApiConfig.normalize(input)
                if (normalized.isBlank()) {
                    error = "请输入服务器地址"
                } else {
                    ApiConfig.setBaseUrl(normalized)
                    onSaved()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("保存并继续") }
        if (!firstRun && onCancel != null) {
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onCancel) { Text("取消") }
        }
    }
}
