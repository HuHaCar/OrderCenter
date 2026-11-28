export type CouponType = 'CASH' | 'DISCOUNT'

export interface Coupon {
  id: number
  type: CouponType
  amount: number | null
  discount: number | null
}

export interface CouponQuery {
  type: CouponType
  page: number
  size: number
}
