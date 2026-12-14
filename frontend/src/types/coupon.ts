export type CouponType = 'CASH' | 'DISCOUNT'

export interface Coupon {
  id: number
  code: string
  type: CouponType
  amount: number | null
  discount: number | null
  validFrom: string
  validTo: string
  expired: boolean
}

export interface CouponQuery {
  type: CouponType
  page: number
  size: number
}
