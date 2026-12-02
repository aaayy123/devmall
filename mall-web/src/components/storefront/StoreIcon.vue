<script setup lang="ts">
const paths = {
  moon: 'M20.8 15.3A9 9 0 0 1 8.7 3.2a9 9 0 1 0 12.1 12.1z',
  bell: 'M18 8a6 6 0 0 0-12 0c0 6-3 6-3 8h18c0-2-3-2-3-8m-8 11a2 2 0 0 0 4 0',
  chat: 'M5 5h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H9l-5 4v-4a2 2 0 0 1-1-2V7a2 2 0 0 1 2-2z M8 9h8m-8 4h5',
  shop: 'M3 9 5 4h14l2 5v2a2 2 0 0 1-2 2 2 2 0 0 1-2-2 2 2 0 0 1-2 2 3 3 0 0 1-3-2 3 3 0 0 1-3 2 2 2 0 0 1-2-2 2 2 0 0 1-2 2 2 2 0 0 1-2-2V9z M5 13v7h14v-7m-9 7v-5h4v5',
  bag: 'M5 8h14l1.4 13H3.6L5 8z M9 9V6a3 3 0 0 1 6 0v3',
  search: 'M21 21l-4.4-4.4 M18 10.5a7.5 7.5 0 1 1-15 0 7.5 7.5 0 0 1 15 0z',
  chevron: 'm6 9 6 6 6-6',
  close: 'm6 6 12 12M18 6 6 18',
  heart:
    'M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8l1.1 1.1 7.8 7.8 7.8-7.8 1-1.1a5.5 5.5 0 0 0 0-7.8z',
  cart: 'M2 3h3l2.4 11.3a2 2 0 0 0 2 1.6h7.9a2 2 0 0 0 2-1.6L21 7H6 M10 21a1 1 0 1 1-2 0 1 1 0 0 1 2 0z M19 21a1 1 0 1 1-2 0 1 1 0 0 1 2 0z',
  headphones:
    'M3 13v-1a9 9 0 0 1 18 0v1 M3 13h4v7H5a2 2 0 0 1-2-2v-5z M21 13h-4v7h2a2 2 0 0 0 2-2v-5z',
  keyboard:
    'M4 6h16a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z M6 10h.1m3.9 0h.1m3.9 0h.1m3.9 0h.1M6 14h.1m3.9 0h4m4 0h.1',
  watch:
    'M9 8l1-5h4l1 5m-6 8 1 5h4l1-5 M9 8h6a3 3 0 0 1 3 3v2a3 3 0 0 1-3 3H9a3 3 0 0 1-3-3v-2a3 3 0 0 1 3-3z M12 10v2l1 1',
  speaker:
    'M6 3h12a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z M15.5 14a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0z M12 7h.1',
  sparkle: 'M12 2l2.4 7.6L22 12l-7.6 2.4L12 22l-2.4-7.6L2 12l7.6-2.4L12 2z',
}

defineProps<{ name: keyof typeof paths }>()
</script>

<template>
  <svg
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.7"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
    focusable="false"
  >
    <path :d="paths[name]" />
  </svg>
</template>
