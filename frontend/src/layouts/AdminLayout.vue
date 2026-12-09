<template>
  <a-layout class="admin-layout">
    <a-layout-sider
      v-model:collapsed="collapsed"
      :trigger="null"
      collapsible
      :width="224"
      :collapsed-width="72"
      class="admin-sider"
    >
      <div class="admin-brand">
        <span class="admin-brand__mark">OC</span>
        <span v-show="!collapsed" class="admin-brand__name">OrderCenter</span>
      </div>

      <a-menu
        mode="inline"
        theme="light"
        :selected-keys="selectedKeys"
        class="admin-menu"
        @click="handleMenuClick"
      >
        <a-menu-item
          v-for="item in visibleMenuItems"
          :key="item.key"
        >
          <component :is="item.icon" />
          <span>{{ item.label }}</span>
        </a-menu-item>
      </a-menu>

      <div v-show="!collapsed" class="admin-sider__footer">
        <span class="admin-sider__dot"></span>
        <span>本地开发 · localhost:8080</span>
      </div>
    </a-layout-sider>

    <a-layout>
      <a-layout-header class="admin-header">
        <div class="admin-header__left">
          <a-button type="text" class="admin-header__trigger" @click="collapsed = !collapsed">
            <MenuUnfoldOutlined v-if="collapsed" />
            <MenuFoldOutlined v-else />
          </a-button>
          <div>
            <div class="admin-header__eyebrow">ORDER OPERATIONS</div>
            <div class="admin-header__title">{{ pageTitle }}</div>
          </div>
        </div>

        <div class="admin-header__right">
          <NotificationBell />
          <a-popover
            :open="userMenuOpen || loggingOut"
            :trigger="['hover', 'click']"
            placement="bottomRight"
            :mouse-enter-delay="0.1"
            :mouse-leave-delay="0.2"
            @open-change="handleUserMenuOpenChange"
          >
            <template #content>
              <a-button
                type="text"
                danger
                class="admin-header__logout-option"
                :loading="loggingOut"
                @click="handleLogout"
              >
                <template #icon><LogoutOutlined /></template>
                {{ loggingOut ? '退出中...' : '退出登录' }}
              </a-button>
            </template>

            <div class="admin-header__user">
              <a-avatar class="admin-header__avatar">{{ avatarText }}</a-avatar>
              <div class="admin-header__user-meta">
                <span class="admin-header__user-name">{{ authStore.displayName }}</span>
                <span class="admin-header__user-role">{{ authStore.roleLabel }}</span>
              </div>
            </div>
          </a-popover>
        </div>
      </a-layout-header>

      <a-layout-content class="admin-content">
        <router-view />
      </a-layout-content>
    </a-layout>
  </a-layout>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { message } from 'ant-design-vue'
import { useRoute, useRouter } from 'vue-router'
import {
  BellOutlined,
  GiftOutlined,
  LogoutOutlined,
  MenuFoldOutlined,
  MenuUnfoldOutlined,
  ShoppingCartOutlined,
} from '@ant-design/icons-vue'
import { useAuthStore } from '@/stores/auth'
import NotificationBell from '@/components/business/NotificationBell.vue'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const collapsed = ref(false)
const loggingOut = ref(false)
const userMenuOpen = ref(false)

const menuItems = [
  {
    key: '/orders',
    label: '订单中心',
    icon: ShoppingCartOutlined,
    visible: true,
  },
  {
    key: '/sales',
    label: '业务员',
    icon: ShoppingCartOutlined,
    visible: true,
  },
  {
    key: '/coupons',
    label: '优惠券',
    icon: GiftOutlined,
    visible: true,
  },
  {
    key: '/notifications',
    label: '系统消息',
    icon: BellOutlined,
    // 系统消息通过右上角铃铛进入，不在左侧菜单展示
    visible: false,
  },
]

const visibleMenuItems = computed(() =>
  menuItems.filter((item) => item.visible),
)

const avatarText = computed(() => authStore.displayName.slice(0, 1))
const selectedKeys = computed(() => [
  route.path.startsWith('/notifications') ? '/notifications' : route.path,
])
const pageTitle = computed(() =>
  typeof route.meta.title === 'string' ? route.meta.title : '订单中心',
)

function handleMenuClick({ key }: { key: string }) {
  // if (key === '/orders') {
     router.push(key)
  // }
}

function handleUserMenuOpenChange(open: boolean) {
  if (loggingOut.value) {
    userMenuOpen.value = true
    return
  }
  userMenuOpen.value = open
}

async function handleLogout() {
  if (loggingOut.value) return

  userMenuOpen.value = true
  loggingOut.value = true
  try {
    await authStore.logout()
    await router.replace('/login')
  } catch (error) {
    userMenuOpen.value = false
    message.error(error instanceof Error ? error.message : '退出登录失败')
  } finally {
    loggingOut.value = false
  }
}
</script>

<style scoped>
.admin-layout {
  min-height: 100vh;
  background: var(--app-bg);
}

.admin-sider {
  position: sticky;
  top: 0;
  height: 100vh;
  overflow: hidden;
  background: #fff;
  border-right: 1px solid var(--app-border);
}

.admin-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 72px;
  padding: 0 22px;
  border-bottom: 1px solid var(--app-border);
}

.admin-brand__mark {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: linear-gradient(135deg, #1677ff, #0958d9);
  color: #fff;
  font-size: 13px;
  font-weight: 800;
  letter-spacing: 0.03em;
  box-shadow: 0 6px 14px rgba(22, 119, 255, 0.28);
}

.admin-brand__name {
  color: #162033;
  font-size: 16px;
  font-weight: 700;
  letter-spacing: -0.01em;
}

.admin-menu {
  padding: 14px 10px;
  border-inline-end: 0 !important;
}

.admin-menu :deep(.ant-menu-item) {
  height: 44px;
  line-height: 44px;
  margin-block: 4px;
  border-radius: 10px;
  color: #526079;
}

.admin-menu :deep(.ant-menu-item-selected) {
  color: #0958d9;
  font-weight: 600;
  background: #eaf2ff;
}

.admin-sider__footer {
  position: absolute;
  right: 20px;
  bottom: 22px;
  left: 20px;
  display: flex;
  align-items: center;
  gap: 8px;
  padding-top: 14px;
  border-top: 1px solid var(--app-border);
  color: #9aa6b8;
  font-size: 11px;
  white-space: nowrap;
}

.admin-sider__dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #1677ff;
  box-shadow: 0 0 0 3px rgba(22, 119, 255, 0.12);
}

.admin-header {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 72px;
  padding: 0 28px;
  background: rgba(255, 255, 255, 0.92);
  border-bottom: 1px solid var(--app-border);
  backdrop-filter: blur(12px);
}

.admin-header__left,
.admin-header__right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.admin-header__left {
  gap: 14px;
}

.admin-header__trigger {
  color: #5d6b82;
}

.admin-header__eyebrow {
  color: #9aa6b8;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.14em;
  line-height: 1.4;
}

.admin-header__title {
  color: #162033;
  font-size: 18px;
  font-weight: 700;
  line-height: 1.3;
}

.admin-header__right {
  gap: 14px;
}

.admin-header__env {
  padding: 3px 8px;
  border: 1px solid #d6e4ff;
  border-radius: 6px;
  background: #f0f6ff;
  color: #1677ff;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.admin-header__avatar {
  background: #162033;
  color: #fff;
  font-size: 11px;
}

.admin-header__user {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 5px 8px 5px 6px;
  border-radius: 12px;
  cursor: pointer;
  transition: background-color 0.18s ease;
}

.admin-header__user:hover {
  background: #f4f8ff;
}

.admin-header__user-meta {
  display: flex;
  flex-direction: column;
  min-width: 68px;
  max-width: 140px;
  line-height: 1.3;
}

.admin-header__user-name {
  overflow: hidden;
  color: #162033;
  font-size: 13px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.admin-header__user-role {
  color: #98a3b3;
  font-size: 10px;
}

.admin-header__logout-option {
  width: 100%;
  justify-content: flex-start;
  padding-inline: 8px;
  text-align: left;
}

.admin-content {
  min-width: 0;
  padding: 16px;
}

@media (max-width: 900px) {
  .admin-sider {
    display: none;
  }

  .admin-header {
    padding: 0 16px;
  }

  .admin-header__trigger {
    display: none;
  }

  .admin-content {
    padding: 16px;
  }
}
</style>
