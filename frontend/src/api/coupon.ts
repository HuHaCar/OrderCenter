import http, { unwrap } from './http'
import type { Coupon, CouponQuery } from '@/types/coupon'
import type { PageResult } from '@/types/order'

export function getCoupons(params: CouponQuery): Promise<PageResult<Coupon>> {
  return unwrap<PageResult<Coupon>>(
    http.get('/queryCoupons', { params }),
  )
}

export function getAvailableCoupons(): Promise<Coupon[]> {
  return unwrap<Coupon[]>(http.get('/availableCoupons'))
}
