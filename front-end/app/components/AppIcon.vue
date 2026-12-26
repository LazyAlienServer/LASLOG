<script setup lang="ts">
withDefaults(defineProps<{ name: string, size?: number }>(), { size: 22 })
const paths: Record<string, string> = {
  home: 'M3 10 12 3l9 7v10a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1z',
  server: 'M4 3h16v7H4zM4 14h16v7H4zM7 6.5h.01M7 17.5h.01M11 6.5h6M11 17.5h6',
  bell: 'M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4',
  refresh: 'M20 7v5h-5M20 12a8 8 0 1 0-2.3 5.7',
  user: 'M16 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0M4 21v-2a8 6 0 0 1 16 0v2z',
  users: 'M15 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0M3 21v-2a8 6 0 0 1 16 0v2zM18 3a4 4 0 0 1 0 8M21 15a6 6 0 0 1 2 5',
  settings: 'm9 3 6 0 1 4 4 1 2 5-3 3 0 4-5 2-3-3-4 0-2-5 3-3 0-4zM15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0',
  shield: 'm12 3 9 4v5c0 5-5 8-9 10-4-2-9-5-9-10V7zM8 12l3 3 5-6',
  key: 'M15 3a6 6 0 1 1-4 10L3 21H1v-4l8-8a6 6 0 0 1 6-6M16 7h.01',
  ticket: 'M3 5h18v5a2 2 0 0 0 0 4v5H3v-5a2 2 0 0 0 0-4zM15 5v3M15 11v2M15 16v3',
  network: 'M9 3h6v6H9zM2 17h6v5H2zM16 17h6v5h-6zM12 9v4M5 17v-4h14v4',
  activity: 'M2 12h5l3-8 4 16 3-8h5',
  file: 'M5 2h10l4 4v16H5zM14 2v6h5M8 12h8M8 16h8',
  arrow: 'M4 12h16M14 6l6 6-6 6',
  globe: 'M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0M2 12h20M12 2c5 5 5 15 0 20-5-5-5-15 0-20',
  cube: 'm12 2 10 5v10l-10 5-10-5V7zM2 7l10 5 10-5M12 12v10',
  check: 'm5 12 4 4L19 6',
  heart: 'M20.8 4.7a5.5 5.5 0 0 0-7.8 0l-1 1-1-1a5.5 5.5 0 0 0-7.8 7.8l1 1 7.8 7.8 7.8-7.8 1-1a5.5 5.5 0 0 0 0-7.8Z',
  search: 'M16.5 16.5 21 21M18 10.5a7.5 7.5 0 1 1-15 0 7.5 7.5 0 0 1 15 0z',
}
</script>

<template>
  <svg :width="size" :height="size" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path :d="paths[name] ?? paths.cube" /></svg>
</template>
