<template>
  <span class="cms-brand" dir="ltr" translate="no">
    <svg aria-hidden="true" width="38" height="28" viewBox="0 0 40 28">
      <path fill="#1161ed" d="M1 4Q0 2 3 2h6q1 0 2 2l9 19-1 3h-6Q12 26 11 24Z"/>
      <path fill="#3289ff" d="M12 25 23 2q1-2 3-2h5q2 0 1 2L21 25q-.5 1-2 1h-6Z"/>
      <path fill="#1161ed" d="m30 10 8-4q2-1 2 2v10q0 2-2 1l-8-4Z"/>
    </svg>
    VLStream CMS
  </span>
</template>

<style scoped>
.cms-brand {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  font: 700 22px/1.2 'Segoe UI', Arial, sans-serif;
  color: #10234a;
  letter-spacing: -.5px;
  white-space: nowrap;
}
:global(html.dark .cms-brand) { color: #eef3ff; }
</style>
