import { createDevProxy } from './config/proxy'

export default defineNuxtConfig({
  compatibilityDate: '2026-10-11',
  ssr: false,
  devtools: { enabled: false },
  modules: ['@nuxt/eslint'],
  css: ['@fontsource/poppins/latin-400.css', '@fontsource/poppins/latin-500.css', '@fontsource/poppins/latin-600.css', '@fontsource/poppins/latin-700.css', '@fontsource/poppins/latin-800.css', '~/assets/css/main.css'],
  app: {
    head: {
      title: 'LAS LOG',
      htmlAttrs: { lang: 'zh-CN' },
      meta: [
        { name: 'description', content: 'LAS LOG 社区协作与 Minecraft 访问管理。' },
        { name: 'referrer', content: 'strict-origin-when-cross-origin' },
        { name: 'robots', content: 'noindex, nofollow' },
      ],
      link: [{ rel: 'icon', type: 'image/svg+xml', href: '/favicon.svg' }],
      script: [{ src: '/brand/theme.js', tagPriority: 'critical' }],
    },
  },
  nitro: { devProxy: createDevProxy(process.env.LASLOG_DEV_BFF_TARGET) },
  typescript: { strict: true },
})
