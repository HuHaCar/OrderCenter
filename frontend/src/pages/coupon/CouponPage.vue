<template>
  <div class="coupon-page">
    <div class="coupon-page__header">
      <a-tabs
        v-model:activeKey="activeType"
        class="coupon-tabs"
        @change="handleTabChange"
      >
        <a-tab-pane key="CASH" tab="现金券" />
        <a-tab-pane key="DISCOUNT" tab="折扣券" />
      </a-tabs>
    </div>

    <div class="coupon-page__scroll">
      <a-alert
        v-if="errorMessage"
        class="coupon-page__alert"
        type="error"
        show-icon
        :message="errorMessage"
      />

      <a-spin :spinning="loading">
        <a-empty
          v-if="!loading && !coupons.length"
          description="暂无优惠券"
        />

        <div v-else class="coupon-grid">
          <div
            v-for="coupon in coupons"
            :key="coupon.id"
            class="coupon-card"
            :class="[
              `coupon-card--${coupon.type === 'CASH' ? 'cash' : 'discount'}`,
              { 'coupon-card--expired': coupon.expired, 'coupon-card--usable': !coupon.expired },
            ]"
            @click="useCoupon(coupon)"
          >
            <div class="coupon-card__value">
              <span v-if="coupon.type === 'CASH'" class="coupon-card__currency">¥</span>
              <strong>
                {{ coupon.type === 'CASH' ? coupon.amount : coupon.discount }}
              </strong>
              <span v-if="coupon.type === 'DISCOUNT'" class="coupon-card__unit">折</span>
            </div>

            <div class="coupon-card__content">
              <span class="coupon-card__type">
                {{ coupon.type === 'CASH' ? '现金券' : '折扣券' }}
              </span>
              <span class="coupon-card__use">
                {{ coupon.expired ? '已过期' : '立即使用' }}
              </span>
            </div>
            <span class="coupon-card__valid-to">
              有效期至 {{ formatDateTime(coupon.validTo) }}
            </span>
            <span class="coupon-card__code">编号：{{ coupon.code }}</span>
          </div>
        </div>
      </a-spin>
    </div>

    <div class="coupon-page__footer">
      <span class="coupon-page__hint">
        当前有 {{ total }} 张{{ typeLabel }}
      </span>
      <a-pagination
        :current="page"
        :page-size="pageSize"
        :total="total"
        :show-size-changer="true"
        :page-size-options="['10', '20', '50']"
        :show-total="showTotal"
        @change="handlePageChange"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { useRouter } from 'vue-router'
import { getCoupons } from '@/api/coupon'
import { formatDateTime } from '@/utils/format'
import type { Coupon, CouponType } from '@/types/coupon'

const router = useRouter()
const activeType = ref<CouponType>('CASH')
const page = ref(1)
const pageSize = ref(10)
const total = ref(0)
const coupons = ref<Coupon[]>([])
const loading = ref(false)
const errorMessage = ref('')
let requestSeq = 0

const typeLabel = computed(() =>
  activeType.value === 'CASH' ? '现金券' : '折扣券',
)

async function loadCoupons() {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''

  try {
    const result = await getCoupons({
      type: activeType.value,
      page: page.value,
      size: pageSize.value,
    })
    if (seq !== requestSeq) return

    coupons.value = result.records
    total.value = result.total
  } catch (error) {
    if (seq !== requestSeq) return
    coupons.value = []
    total.value = 0
    errorMessage.value = error instanceof Error
      ? error.message
      : '优惠券加载失败'
    message.error(errorMessage.value)
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function handleTabChange(key: string | number) {
  activeType.value = key as CouponType
  page.value = 1
}

function handlePageChange(nextPage: number, nextSize: number) {
  if (nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
    return
  }
  page.value = nextPage
}

function useCoupon(coupon: Coupon) {
  if (coupon.expired) return

  // 跳转订单页，并通过 query 触发打开新建弹窗
  void router.push({
    path: '/orders',
    query: {
      create: '1',
      couponId: String(coupon.id),
    },
  })
}

function showTotal(value: number) {
  return `共 ${value} 张`
}

watch(
  [activeType, page, pageSize],
  () => {
    void loadCoupons()
  },
  { immediate: true },
)
</script>

<style scoped>
.coupon-page {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 104px);
  max-width: 1440px;
  margin: 0 auto;
  overflow: hidden;
  padding: 4px 0 16px;
}

.coupon-page__header {
  flex: none;
  margin-bottom: 10px;
  padding: 0 4px;
}

.coupon-page__scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 2px 4px 20px;
}

.coupon-page__alert {
  margin-bottom: 12px;
}

.coupon-tabs :deep(.ant-tabs-nav) {
  margin-bottom: 0;
}

.coupon-tabs :deep(.ant-tabs-tab) {
  padding: 8px 4px 12px;
  color: #7c889b;
  font-size: 15px;
}

.coupon-tabs :deep(.ant-tabs-tab-active .ant-tabs-tab-btn) {
  color: #162033;
  font-weight: 700;
}

.coupon-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(270px, 1fr));
  gap: 18px;
}

.coupon-card {
  --coupon-color: #e51c3a;
  --coupon-deep-color: #bd102c;
  --coupon-cutout: var(--app-bg);
  position: relative;
  display: flex;
  align-items: center;
  min-height: 136px;
  padding: 20px 30px 20px 38px;
  border-radius: 14px 0 0 14px;
  background:
    linear-gradient(120deg, rgba(255, 255, 255, 0.1), transparent 45%),
    linear-gradient(135deg, var(--coupon-color), var(--coupon-deep-color));
  color: #fff;
  box-shadow: 0 10px 22px rgba(32, 51, 84, 0.11);
}

.coupon-card--discount {
  --coupon-color: #ffad33;
  --coupon-deep-color: #f2870b;
}

.coupon-card--usable {
  cursor: pointer;
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}

.coupon-card--usable:hover {
  transform: translateY(-2px);
  box-shadow: 0 14px 26px rgba(32, 51, 84, 0.16);
}

/* 过期优惠券整体置灰 */
.coupon-card.coupon-card--expired {
  --coupon-color: #a8b0bb;
  --coupon-deep-color: #7d8794;
  opacity: 0.82;
  box-shadow: 0 6px 16px rgba(32, 51, 84, 0.08);
}

.coupon-card--expired .coupon-card__use {
  background: #f1f3f6;
  color: #7d8794;
}

/* 左侧半圆缺口 */
.coupon-card::before {
  content: '';
  position: absolute;
  top: 50%;
  left: -12px;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: var(--coupon-cutout);
  transform: translateY(-50%);
}

/* 右侧锯齿缺口 */
.coupon-card::after {
  content: '';
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  width: 12px;
  background:
    radial-gradient(circle at 12px 50%, var(--coupon-cutout) 0 4.5px, transparent 5px)
    0 0 / 12px 16px repeat-y;
  pointer-events: none;
}

.coupon-card__value {
  display: flex;
  align-items: baseline;
  justify-content: center;
  min-width: 104px;
  padding-right: 20px;
  border-right: 1px dashed rgba(255, 255, 255, 0.5);
}

.coupon-card__currency {
  margin-right: 3px;
  font-size: 20px;
  font-weight: 500;
}

.coupon-card__value strong {
  font-size: 49px;
  font-weight: 800;
  letter-spacing: -0.04em;
  line-height: 1;
}

.coupon-card__unit {
  margin-left: 3px;
  font-size: 19px;
  font-weight: 700;
}

.coupon-card__content {
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  min-width: 0;
  padding-left: 21px;
}

.coupon-card__type {
  color: rgba(255, 255, 255, 0.94);
  font-size: 19px;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.coupon-card__use {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 88px;
  padding: 4px 12px;
  border-radius: 999px;
  background: #fff;
  color: var(--coupon-deep-color);
  font-size: 11px;
  font-weight: 700;
}

.coupon-card__valid-to {
  position: absolute;
  top: 8px;
  right: 20px;
  color: rgba(255, 255, 255, 0.68);
  font-size: 10px;
  font-variant-numeric: tabular-nums;
}

.coupon-card__code {
  position: absolute;
  bottom: 7px;
  left: 38px;
  color: rgba(255, 255, 255, 0.62);
  font-size: 10px;
  font-variant-numeric: tabular-nums;
  letter-spacing: 0.03em;
}

.coupon-page__footer {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 4px 0;
  border-top: 1px solid rgba(233, 237, 243, 0.8);
}

.coupon-page__hint {
  color: #7c889b;
  font-size: 12px;
}

@media (max-width: 760px) {
  .coupon-page {
    height: calc(100vh - 104px);
  }

  .coupon-grid {
    grid-template-columns: 1fr;
  }

  .coupon-page__footer {
    align-items: flex-end;
    flex-direction: column;
  }
}
</style>
