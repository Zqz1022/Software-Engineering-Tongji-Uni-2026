<script setup lang="ts">
defineProps<{ name: keyof typeof paths }>()

const paths = {
  shield: 'M12 2l8 4v6c0 5-8 10-8 10S4 17 4 12V6z M8 12l3 3 5-6',
  report: 'M5 21V3 M5 4c4-3 8 3 14 0v10c-6 3-10-3-14 0',
  search: 'M18 10.5a7.5 7.5 0 1 1-15 0 7.5 7.5 0 1 1 15 0 M16 16l5 5',
  plaza: 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
  chat: 'M21 11.5a8.5 8.5 0 0 1-8.5 8.5H4l-3 2 2-6a8.5 8.5 0 1 1 18-4.5 M7 10h10 M7 14h6',
  vip: 'M3 6l5 4 4-7 4 7 5-4-2 12H5L3 6z M6 21h12',
  account: 'M16 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0 M4 21v-2a8 8 0 0 1 16 0v2',
  chevron: 'M6 9l6 6 6-6',
  logout: 'M9 4H4v16h5 M13 8l4 4-4 4 M8 12h13',
  write: 'M14 5l5 5 M4 20l5-1 12-12-5-5L4 14z M13 20h8',
  group:
    'M13 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0 M2 21v-1a7 6 0 0 1 14 0v1 M16 4a4 4 0 0 1 0 8 M18 15q4 1 4 6',
  book: 'M12 6Q8 3 2 5v14q6-2 10 1 4-3 10-1V5q-6-2-10 1v14',
  coffee:
    'M3 8h14v6a5 5 0 0 1-5 5H8a5 5 0 0 1-5-5z M17 9h2a3 3 0 0 1 0 6h-2 M7 3v2 M11 3v2 M3 22h14',
  calendar:
    'M4 5h16a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1 M7 3v4 M17 3v4 M3 10h18 M8 15l3 3 5-5',
  pin: 'M20 10c0 5-8 12-8 12S4 15 4 10a8 8 0 0 1 16 0 M15 10a3 3 0 1 1-6 0 3 3 0 0 1 6 0',
  comment: 'M21 11a9 8 0 0 1-9 8H9l-6 3 1.5-6.5A9 8 0 1 1 21 11Z',
}
</script>

<template>
  <svg
    class="app-icon"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.6"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
  >
    <path :d="paths[name]" />
  </svg>
</template>
