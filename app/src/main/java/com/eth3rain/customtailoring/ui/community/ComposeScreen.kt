package com.eth3rain.customtailoring.ui.community

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eth3rain.customtailoring.data.local.PhotoStore
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.EXAMPLE_CONSENT_TEXT
import com.eth3rain.customtailoring.domain.EXAMPLE_CONSENT_TITLE
import com.eth3rain.customtailoring.domain.MAX_POST_IMAGES
import com.eth3rain.customtailoring.domain.MAX_POST_TEXT
import com.eth3rain.customtailoring.domain.PostDraft
import com.eth3rain.customtailoring.domain.PostTopics
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.communityAccess
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.EmptyState
import com.eth3rain.customtailoring.ui.components.ErrorNotice
import com.eth3rain.customtailoring.ui.components.PhotoGrid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ComposeUiState(
    val loaded: Boolean = false,
    /** 要编辑的动态已经不存在。 */
    val missing: Boolean = false,
    /** 现在的账户能不能发动态；本地账户只能浏览社区。 */
    val canPublish: Boolean = true,
    val editingId: String? = null,
    val text: String = "",
    val imagePaths: List<String> = emptyList(),
    val allowAsExample: Boolean = false,
    val importing: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
) {
    val isEditing: Boolean get() = editingId != null

    val hasImages: Boolean get() = imagePaths.isNotEmpty()

    val canSubmit: Boolean
        get() = loaded && canPublish && !importing && !busy && (text.isNotBlank() || imagePaths.isNotEmpty())
}

class ComposeViewModel(
    private val container: AppContainer,
    postId: String?,
) : ViewModel() {

    private val _state = MutableStateFlow(ComposeUiState())
    val state: StateFlow<ComposeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val post = postId?.let { container.community.post(it) }
            _state.value = if (postId != null && post == null) {
                ComposeUiState(loaded = true, missing = true)
            } else {
                ComposeUiState(
                    loaded = true,
                    editingId = post?.id,
                    text = post?.text.orEmpty(),
                    imagePaths = post?.imagePaths.orEmpty(),
                    allowAsExample = post?.allowAsExample == true,
                )
            }
        }
        // 只有云端账户能发动态：登录、退出之后跟着变
        container.communityAccess(viewModelScope)
            .onEach { allowed -> _state.update { it.copy(canPublish = allowed) } }
            .launchIn(viewModelScope)
    }

    fun setText(value: String) {
        _state.update { it.copy(text = value.take(MAX_POST_TEXT)) }
    }

    fun setConsent(value: Boolean) {
        _state.update { it.copy(allowAsExample = value) }
    }

    fun newCaptureTarget(): PhotoStore.CaptureTarget = container.postPhotos.newCaptureTarget()

    fun discardCapture(target: PhotoStore.CaptureTarget) = container.postPhotos.discardCapture(target)

    fun addFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val room = roomForImages()
            val imported = uris.take(room).mapNotNull { container.postPhotos.import(it) }
            finishImport(imported, room, "没能读取这些图片，请换一张试试")
        }
    }

    fun addFromCapture(target: PhotoStore.CaptureTarget) {
        _state.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            val room = roomForImages()
            val imported = container.postPhotos.importFile(target.file.path)
            container.postPhotos.discardCapture(target)
            finishImport(listOfNotNull(imported), room, "没能读取刚拍的照片")
        }
    }

    /** 还能放几张。 */
    private fun roomForImages(): Int = (MAX_POST_IMAGES - _state.value.imagePaths.size).coerceAtLeast(0)

    /** 并入导入好的图片；超出上限的那些导入文件随即删掉。 */
    private fun finishImport(imported: List<String>, room: Int, failure: String) {
        imported.drop(room).forEach(container.postPhotos::delete)
        val added = imported.take(room)
        _state.update {
            it.copy(
                imagePaths = (it.imagePaths + added).take(MAX_POST_IMAGES),
                importing = false,
                error = if (added.isEmpty()) failure else null,
            )
        }
    }

    /** 只有新发布的动态能去掉已选的图；编辑时配图不能更换。 */
    fun removeImage(path: String) {
        if (_state.value.isEditing) return
        _state.update { it.copy(imagePaths = it.imagePaths - path) }
        container.postPhotos.delete(path)
    }

    fun submit(onDone: () -> Unit) {
        val current = _state.value
        if (!current.canSubmit) return
        _state.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            val id = current.editingId
            if (id == null) {
                container.community.publish(PostDraft(current.text, current.imagePaths, current.allowAsExample))
            } else {
                container.community.update(id, current.text, current.allowAsExample)
            }
            _state.update { it.copy(busy = false) }
            onDone()
        }
    }
}

/** 发布或编辑一条动态。只有云端账户能发动态：本地账户进来时发布按钮不可用，页面上给出原因（[onSignIn] 进入账户页）。 */
@Composable
fun ComposeScreen(
    postId: String?,
    onClose: () -> Unit,
    onSignIn: () -> Unit,
) {
    val vm: ComposeViewModel = appViewModel(key = "compose") { ComposeViewModel(it, postId) }
    val state by vm.state.collectAsStateWithLifecycle()

    var pendingCapture by remember { mutableStateOf<PhotoStore.CaptureTarget?>(null) }
    var showTerms by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_POST_IMAGES),
    ) { uris -> vm.addFromUris(uris) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val target = pendingCapture
        pendingCapture = null
        if (target != null) {
            if (saved) vm.addFromCapture(target) else vm.discardCapture(target)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        BackTopBar(
            title = if (state.isEditing) "编辑动态" else "发布动态",
            onBack = onClose,
            actions = {
                TextButton(
                    onClick = { vm.submit(onClose) },
                    enabled = state.canSubmit,
                ) { Text(if (state.isEditing) "保存" else "发布", fontWeight = FontWeight.SemiBold) }
            },
        )

        when {
            !state.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }

            state.missing -> EmptyState(
                icon = Icons.Outlined.Edit,
                title = "动态不存在",
                subtitle = "它可能已经被删除",
                modifier = Modifier.fillMaxWidth(),
                actionLabel = "返回",
                onAction = onClose,
            )

            else -> Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding(),
            ) {
                Spacer(Modifier.height(12.dp))
                // 本地账户只能浏览社区：发布按钮不可用，这里给出原因和去账户页的入口
                if (!state.canPublish) {
                    SignInNotice(onSignIn = onSignIn)
                    Spacer(Modifier.height(12.dp))
                }
                OutlinedTextField(
                    value = state.text,
                    onValueChange = vm::setText,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("分享你的制衣效果，或聊聊量体、制版的心得。输入 # 可以加话题，例如 #衬衫") },
                    minLines = 4,
                    maxLines = 12,
                    supportingText = { Text("${state.text.length} / $MAX_POST_TEXT") },
                    shape = MaterialTheme.shapes.large,
                )

                Spacer(Modifier.height(16.dp))
                Text("话题", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                val topics = remember(state.text) { PostTopics.extract(state.text) }
                if (topics.isEmpty()) {
                    Text(
                        "还没有话题。在文字里写 #加内容，就会被识别成话题，方便别人搜到。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    TopicChips(topics)
                }

                Spacer(Modifier.height(16.dp))
                Text("配图", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                if (state.isEditing) {
                    Text(
                        "发布后配图不能更换，只能修改文字。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.importing) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (state.hasImages) {
                    Spacer(Modifier.height(8.dp))
                    PhotoGrid(
                        paths = state.imagePaths,
                        onRemove = if (state.isEditing) null else vm::removeImage,
                    )
                }
                if (!state.isEditing) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            enabled = !state.importing && state.imagePaths.size < MAX_POST_IMAGES,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("相册", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val target = vm.newCaptureTarget()
                                pendingCapture = target
                                camera.launch(target.uri)
                            },
                            enabled = !state.importing && state.imagePaths.size < MAX_POST_IMAGES,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("拍照", maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "最多 $MAX_POST_IMAGES 张，已选 ${state.imagePaths.size} 张",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(20.dp))
                ConsentRow(
                    checked = state.allowAsExample,
                    enabled = state.hasImages,
                    onChange = vm::setConsent,
                    onReadTerms = { showTerms = true },
                )

                state.error?.let { error ->
                    Spacer(Modifier.height(12.dp))
                    ErrorNotice(error)
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    if (showTerms) {
        AlertDialog(
            onDismissRequest = { showTerms = false },
            title = { Text(EXAMPLE_CONSENT_TITLE) },
            text = { Text(EXAMPLE_CONSENT_TEXT) },
            confirmButton = { TextButton(onClick = { showTerms = false }) { Text("知道了") } },
        )
    }
}

/** 拍摄示例授权：自愿勾选，不勾选也能发布。 */
@Composable
private fun ConsentRow(
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    onReadTerms: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (enabled) it.clickable { onChange(!checked) } else it },
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text("同意用作拍摄示例", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(
                if (enabled) {
                    "量体第一步的拍摄要点里会展示这些照片，帮助其他用户拍出合格的照片。"
                } else {
                    "给这条动态加上照片后，可以授权把它们用作拍摄示例。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = onReadTerms,
                contentPadding = PaddingValues(0.dp),
            ) { Text("查看授权说明") }
        }
    }
}
