<template>
  <div class="aux-polish address-manage portal-container">
    <div class="page-title">
      <h1>收货地址</h1>
    </div>
    <router-view />
  </div>
</template>

<script setup>
</script>

<style scoped lang="scss">
.address-manage {
  padding-top: 32px;
  padding-bottom: 56px;
  max-width: 860px;
}

.page-title {
  margin-bottom: 18px;

  h1 {
    font-size: 24px;
    font-weight: 800;
    color: var(--gray-900);
  }
}

@media (max-width: 640px) {
  .address-manage {
    padding-top: 24px;
    padding-bottom: 40px;
  }
}
</style>
