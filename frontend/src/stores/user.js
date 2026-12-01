import { defineStore } from 'pinia'
import { getCurrentUser } from '@/api/user'
import { getMyMerchants } from '@/api/merchant'
import { getTokenRole, isValidAppToken, removeToken, setToken, getToken } from '@/utils/auth'
import { onSignedOut, onTokenRefreshed } from '@/utils/authSession'
import { useCartStore } from './cart'
import { useNotificationStore } from './notification'

const resolveTokenRole = (token) => (isValidAppToken(token) ? getTokenRole(token) : null)

export const useUserStore = defineStore('user', {
  state: () => ({
    userInfo: null,
    // 当前用户审核通过的店铺列表（用于判断是否拥有商家身份）
    myMerchants: [],
    // token 中解析出的角色。必须是 state 而非在 getter 里直接读 localStorage：
    tokenRole: resolveTokenRole(getToken())
  }),

  getters: {
    // 是否拥有至少一个已审核通过的店铺
    hasApprovedMerchant: (state) => state.myMerchants.length > 0,

    // 是否为游客身份
    isGuest: (state) => state.tokenRole === 'GUEST'
  },

  actions: {
    initAuthSessionListeners() {
      if (this._authListenersInitialized) return
      this._authListenersInitialized = true

      onSignedOut(() => {
        this.logout()
      })

      onTokenRefreshed((newToken) => {
        this.tokenRole = resolveTokenRole(newToken)
      })
    },

    async fetchUserInfo() {
      this.initAuthSessionListeners()
      const res = await getCurrentUser()
      if (res.code === 200) {
        this.userInfo = res.data
        // 拉取用户信息后，同步获取关联的商家店铺
        await this.fetchMyMerchants()
      }
      return res
    },

    async fetchMyMerchants() {
      try {
        const res = await getMyMerchants()
        if (res.code === 200) {
          this.myMerchants = res.data || []
        }
      } catch (e) {
        this.myMerchants = []
      }
    },

    /** 设置登录用户 token（USER / MERCHANT / ADMIN） */
    setAuthToken(token) {
      this.initAuthSessionListeners()
      setToken(token)
      this.tokenRole = resolveTokenRole(token)
      useCartStore().reset()
      useNotificationStore().reset()
    },

    /** 设置游客 token，不拉取用户信息 */
    setGuestToken(token) {
      this.initAuthSessionListeners()
      setToken(token)
      this.tokenRole = resolveTokenRole(token)
      this.userInfo = null
      this.myMerchants = []
      useCartStore().reset()
      useNotificationStore().reset()
    },

    logout() {
      this.userInfo = null
      this.myMerchants = []
      this.tokenRole = null
      useCartStore().reset()
      useNotificationStore().reset()
      removeToken()
    }
  }
})

