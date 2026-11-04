import withNuxt from './.nuxt/eslint.config.mjs'

export default withNuxt({
  ignores: ['.output/**', 'test-results/**', 'playwright-report/**'],
}, {
  rules: {
    'vue/multi-word-component-names': 'off',
    'vue/html-self-closing': ['error', { html: { void: 'always', normal: 'always', component: 'always' } }],
  },
})
