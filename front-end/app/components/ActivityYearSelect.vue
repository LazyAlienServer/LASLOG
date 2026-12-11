<script setup lang="ts">
import { businessYear } from '~/utils/activity-display'

const year = defineModel<number>({ required: true })
const current = businessYear()
const years = Array.from({ length: current - 1999 }, (_, index) => current - index)
</script>

<template>
  <label>
    <span>统计年份</span>
    <select v-model="year">
      <option v-for="option in years" :key="option" :value="option">{{ option }} 年</option>
    </select>
  </label>
</template>
