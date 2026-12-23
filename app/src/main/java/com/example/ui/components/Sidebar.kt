package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.connectivity.ConnectivityStatus
import com.example.domain.model.AppRoute
import com.example.domain.model.Conversation

@Composable
fun Sidebar(
  currentRoute: AppRoute,
  conversations: List<Conversation>,
  activeConversationId: String?,
  connectivity: ConnectivityStatus,
  showCloseButton: Boolean,
  onCloseDrawer: () -> Unit,
  onNewChat: () -> Unit,
  onNavigate: (AppRoute) -> Unit,
  onSelectConversation: (Conversation) -> Unit,
  onRenameConversation: (Conversation) -> Unit,
  onTogglePinConversation: (Conversation) -> Unit,
  onDuplicateConversation: (Conversation) -> Unit,
  onToggleArchiveConversation: (Conversation) -> Unit,
  onExportConversationJson: (Conversation) -> Unit,
  onExportConversationTxt: (Conversation) -> Unit,
  onDeleteConversation: (Conversation) -> Unit,
  modifier: Modifier = Modifier,
) {
  ModalDrawerSheet(
    modifier = modifier.width(304.dp),
    drawerContainerColor = MaterialTheme.colorScheme.surface,
    drawerContentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Column(
      modifier = Modifier
        .fillMaxHeight()
        .statusBarsPadding()
        .navigationBarsPadding(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BrandLogo(size = 32.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Personal AI",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Local-first assistant",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (showCloseButton) {
          IconButton(
            onClick = onCloseDrawer,
            modifier = Modifier.testTag("drawer_close_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Close navigation menu",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Button(
        onClick = onNewChat,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 6.dp)
          .height(48.dp)
          .testTag("drawer_new_chat_button"),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
      ) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "New Chat",
          style = MaterialTheme.typography.labelLarge,
        )
      }

      Spacer(modifier = Modifier.height(6.dp))

      Column(
        modifier = Modifier
          .weight(1f)
          .verticalScroll(rememberScrollState()),
      ) {
        DrawerNavItem(
          label = "Search Chats",
          selected = currentRoute == AppRoute.SEARCH,
          selectedIcon = Icons.Rounded.Search,
          unselectedIcon = Icons.Outlined.Search,
          onClick = { onNavigate(AppRoute.SEARCH) },
          testTag = "drawer_nav_search",
        )
        DrawerNavItem(
          label = "AI Tools",
          selected = currentRoute == AppRoute.TOOLS,
          selectedIcon = Icons.Rounded.AutoAwesome,
          unselectedIcon = Icons.Outlined.AutoAwesome,
          onClick = { onNavigate(AppRoute.TOOLS) },
          testTag = "drawer_nav_tools",
        )
        DrawerNavItem(
          label = "Email Assistant",
          selected = currentRoute == AppRoute.EMAIL,
          selectedIcon = Icons.Rounded.Email,
          unselectedIcon = Icons.Outlined.Email,
          onClick = { onNavigate(AppRoute.EMAIL) },
          testTag = "drawer_nav_email",
        )
        DrawerNavItem(
          label = "Images",
          selected = currentRoute == AppRoute.IMAGES,
          selectedIcon = Icons.Rounded.Image,
          unselectedIcon = Icons.Outlined.Image,
          onClick = { onNavigate(AppRoute.IMAGES) },
          testTag = "drawer_nav_images",
        )
        DrawerNavItem(
          label = "Documents",
          selected = currentRoute == AppRoute.DOCUMENTS,
          selectedIcon = Icons.Rounded.Description,
          unselectedIcon = Icons.Outlined.Description,
          onClick = { onNavigate(AppRoute.DOCUMENTS) },
          testTag = "drawer_nav_documents",
        )
        DrawerNavItem(
          label = "Memory",
          selected = currentRoute == AppRoute.MEMORY,
          selectedIcon = Icons.Rounded.Psychology,
          unselectedIcon = Icons.Outlined.Psychology,
          onClick = { onNavigate(AppRoute.MEMORY) },
          testTag = "drawer_nav_memory",
        )
        DrawerNavItem(
          label = "AI Models",
          selected = currentRoute == AppRoute.MODELS,
          selectedIcon = Icons.Rounded.Memory,
          unselectedIcon = Icons.Outlined.Memory,
          onClick = { onNavigate(AppRoute.MODELS) },
          testTag = "drawer_nav_models",
        )

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(
          modifier = Modifier.padding(horizontal = 16.dp),
          color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
        )
        Spacer(modifier = Modifier.height(10.dp))

        Text(
          text = "Conversations (${conversations.size})",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
        )

        if (conversations.isEmpty()) {
          Text(
            text = "No conversations saved yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
          )
        } else {
          // No artificial quota — displays all locally persisted conversations
          ConversationList(
            conversations = conversations,
            activeConversationId = if (currentRoute == AppRoute.CHAT) activeConversationId else null,
            onSelectConversation = onSelectConversation,
            onRenameConversation = onRenameConversation,
            onTogglePinConversation = onTogglePinConversation,
            onDuplicateConversation = onDuplicateConversation,
            onToggleArchiveConversation = onToggleArchiveConversation,
            onExportConversationJson = onExportConversationJson,
            onExportConversationTxt = onExportConversationTxt,
            onDeleteConversation = onDeleteConversation,
            showGroupHeaders = true,
            compact = true,
          )
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        DrawerNavItem(
          label = "Settings",
          selected = currentRoute == AppRoute.SETTINGS,
          selectedIcon = Icons.Rounded.Settings,
          unselectedIcon = Icons.Outlined.Settings,
          onClick = { onNavigate(AppRoute.SETTINGS) },
          testTag = "drawer_nav_settings",
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ConnectivityBadge(connectivity = connectivity)
          Text(
            text = "v9.0 · Pt 9",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun DrawerNavItem(
  label: String,
  selected: Boolean,
  selectedIcon: ImageVector,
  unselectedIcon: ImageVector,
  onClick: () -> Unit,
  testTag: String,
) {
  val bg = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface.copy(alpha = 0f)
  val fg = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 10.dp, vertical = 2.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(bg)
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 12.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = if (selected) selectedIcon else unselectedIcon,
      contentDescription = null,
      tint = if (selected) MaterialTheme.colorScheme.secondary else fg,
      modifier = Modifier.size(20.dp),
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = fg,
    )
  }
}
