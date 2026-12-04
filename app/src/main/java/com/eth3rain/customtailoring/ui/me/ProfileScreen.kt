package com.eth3rain.customtailoring.ui.me

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.eth3rain.customtailoring.di.AppContainer
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.UserProfile
import com.eth3rain.customtailoring.ui.appViewModel
import com.eth3rain.customtailoring.ui.components.BackTopBar
import com.eth3rain.customtailoring.ui.components.BoundNumberField
import com.eth3rain.customtailoring.ui.components.BoundTextField
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

class ProfileViewModel(private val container: AppContainer) : ViewModel() {
    val profile: StateFlow<UserProfile> = container.profile.profile

    init {
        viewModelScope.launch { container.profile.ensureLoaded() }
    }

    fun update(transform: (UserProfile) -> UserProfile) {
        viewModelScope.launch { container.profile.update(transform) }
    }

    /** 从相册选一张做头像；换下来的头像文件随即删除。 */
    fun setAvatar(uri: Uri) {
        viewModelScope.launch {
            val imported = container.photos.import(uri) ?: return@launch
            val previous = container.profile.current().avatarPath
            container.profile.update { it.copy(avatarPath = imported) }
            previous?.let(container.photos::delete)
        }
    }

    fun removeAvatar() {
        viewModelScope.launch {
            val previous = container.profile.current().avatarPath ?: return@launch
            container.profile.update { it.copy(avatarPath = null) }
            container.photos.delete(previous)
        }
    }
}

/** 个人资料页。改动即时保存，不需要单独点保存。 */
@Composable
fun ProfileScreen(onBack: () -> Unit) {
    val vm: ProfileViewModel = appViewModel { ProfileViewModel(it) }
    val profile by vm.profile.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(vm::setAvatar)
    }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(title = "个人资料", onBack = onBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
        ) {
            Spacer(Modifier.height(12.dp))
            AvatarRow(
                avatarPath = profile.avatarPath,
                onPick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onRemove = vm::removeAvatar,
            )
            Spacer(Modifier.height(20.dp))

            BoundTextField(
                value = profile.nickname,
                onValueChange = { nickname -> vm.update { it.copy(nickname = nickname.take(UserProfile.MAX_NICKNAME)) } },
                label = "昵称",
                supportingText = "${profile.nickname.length} / ${UserProfile.MAX_NICKNAME}",
            )
            Spacer(Modifier.height(16.dp))

            Text("性别", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            SexSelector(profile.sex, onSelect = { sex -> vm.update { it.copy(sex = sex) } })
            Spacer(Modifier.height(16.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BoundNumberField(
                    value = profile.heightCm,
                    onValue = { value -> vm.update { it.copy(heightCm = value) } },
                    label = "身高",
                    suffix = "cm",
                    modifier = Modifier.weight(1f),
                )
                BoundNumberField(
                    value = profile.weightKg,
                    onValue = { value -> vm.update { it.copy(weightKg = value) } },
                    label = "体重",
                    suffix = "kg",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            BoundNumberField(
                value = profile.age?.toDouble(),
                onValue = { value -> vm.update { it.copy(age = value?.toInt()) } },
                label = "年龄",
                suffix = "岁",
                integerOnly = true,
                modifier = Modifier.fillMaxWidth(0.48f),
            )
            Spacer(Modifier.height(16.dp))

            BoundTextField(
                value = profile.bio,
                onValueChange = { bio -> vm.update { it.copy(bio = bio.take(UserProfile.MAX_BIO)) } },
                label = "简介（选填）",
                placeholder = "介绍一下自己",
                singleLine = false,
                minLines = 2,
                maxLines = 4,
                supportingText = "${profile.bio.length} / ${UserProfile.MAX_BIO}",
            )
            Spacer(Modifier.height(20.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Text(
                    "量体时，大模型会读取你的性别、身高和体重。三项都填好，开始量体后就可以直接采用。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun AvatarRow(avatarPath: String?, onPick: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onPick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (avatarPath != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(File(avatarPath)).build(),
                    contentDescription = "头像",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Icon(
                    Icons.Outlined.Person,
                    contentDescription = "头像",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(44.dp),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("头像", style = MaterialTheme.typography.titleMedium)
            Text(
                "点击从相册选择",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (avatarPath != null) {
                TextButton(
                    onClick = onRemove,
                    contentPadding = PaddingValues(0.dp),
                ) { Text("恢复默认头像") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SexSelector(selected: Sex, onSelect: (Sex) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Sex.entries.forEachIndexed { index, sex ->
            SegmentedButton(
                selected = selected == sex,
                onClick = { onSelect(sex) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = Sex.entries.size),
                label = { Text(sex.label, maxLines = 1) },
            )
        }
    }
}
