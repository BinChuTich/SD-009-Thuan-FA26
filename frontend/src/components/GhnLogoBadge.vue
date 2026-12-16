<script setup>
defineProps({
  height: {
    type: [Number, String],
    default: 16
  },
  dark: {
    type: Boolean,
    default: false
  },
  title: {
    type: String,
    default: 'Giao Hàng Nhanh (GHN Express)'
  }
})
</script>

<template>
  <span class="ghn-inline-badge" :title="title">
    <svg
      class="ghn-inline-svg"
      viewBox="0 0 102 24"
      :style="{ height: typeof height === 'number' ? `${height}px` : height }"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-label="GHN Express"
    >
      <rect width="46" height="24" rx="4" fill="#F26522" />
      <text
        x="23"
        y="17"
        fill="#FFFFFF"
        font-family="-apple-system, BlinkMacSystemFont, 'Arial Black', sans-serif"
        font-weight="900"
        font-size="13"
        font-style="italic"
        text-anchor="middle"
        letter-spacing="0.5"
      >GHN</text>
      <text
        x="51"
        y="17"
        :fill="dark ? '#FFFFFF' : '#003366'"
        font-family="-apple-system, BlinkMacSystemFont, 'Segoe UI', Arial, sans-serif"
        font-weight="900"
        font-size="12"
        font-style="italic"
        letter-spacing="0.3"
      >Express</text>
    </svg>
  </span>
</template>

<style scoped>
.ghn-inline-badge {
  display: inline-flex;
  align-items: center;
  vertical-align: middle;
  line-height: 1;
  flex-shrink: 0;
}

.ghn-inline-svg {
  display: block;
  width: auto;
}
</style>
