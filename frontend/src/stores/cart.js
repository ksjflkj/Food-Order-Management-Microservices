import { defineStore } from 'pinia'
import { addToCart, clearCart, deleteCartItem, getCartList, updateCart } from '@/api/cart'
import { groupCartItemsByMerchant } from '@/utils/microserviceAdapter'

export const useCartStore = defineStore('cart', {
  state: () => ({
    cartList: [],
    loading: false
  }),

  getters: {
    totalCount: (state) =>
      state.cartList.reduce((sum, item) => sum + (Number(item.quantity) || 0), 0),

    totalAmount: (state) =>
      state.cartList
        .reduce((sum, item) => sum + Number(item.price || 0) * (Number(item.quantity) || 0), 0)
        .toFixed(2),

    groupedCart: (state) => groupCartItemsByMerchant(state.cartList),

    isEmpty: (state) => state.cartList.length === 0
  },

  actions: {
    async fetchCartList() {
      this.loading = true
      try {
        const res = await getCartList()
        if (res.code === 200) {
          this.cartList = Array.isArray(res.data) ? res.data : []
        }
        return res
      } catch (error) {
        this.cartList = []
        throw error
      } finally {
        this.loading = false
      }
    },

    async addDish(payload) {
      const res = await addToCart(payload)
      if (res.code === 200) {
        await this.fetchCartList()
      }
      return res
    },

    async updateItemQuantity(item, quantity) {
      const res = await updateCart({
        id: item.id,
        quantity
      })
      if (res.code === 200) {
        await this.fetchCartList()
      }
      return res
    },

    async removeItem(id) {
      const res = await deleteCartItem(id)
      if (res.code === 200) {
        await this.fetchCartList()
      }
      return res
    },

    async clearAll() {
      const res = await clearCart()
      if (res.code === 200) {
        this.cartList = []
      }
      return res
    },

    reset() {
      this.cartList = []
      this.loading = false
    }
  }
})
