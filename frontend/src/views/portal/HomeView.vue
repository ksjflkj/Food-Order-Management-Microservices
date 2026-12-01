<template>
  <div ref="pageRef" class="landing-page aux-polish">
    <a class="skip-link" href="#portal-content">跳至主要内容</a>
    <PortalNavbar />
    <main id="portal-content" tabindex="-1">
      <div class="first-fold">
        <HeroSection :health="systemHealth" />
        <ServiceTicker :health="systemHealth" :services="serviceHealth" />
      </div>
      <StatsBar />
      <ProductShowcase />
      <OrderJourney />
      <ArchDiagram :health="systemHealth" :service-health="serviceHealth" />
      <TechStack />
    </main>
    <PortalFooter />
  </div>
</template>

<script setup>
import { ref } from 'vue'
import PortalNavbar from '@/components/portal/PortalNavbar.vue'
import HeroSection from '@/components/portal/HeroSection.vue'
import ServiceTicker from '@/components/portal/ServiceTicker.vue'
import StatsBar from '@/components/portal/StatsBar.vue'
import ProductShowcase from '@/components/portal/ProductShowcase.vue'
import OrderJourney from '@/components/portal/OrderJourney.vue'
import ArchDiagram from '@/components/portal/ArchDiagram.vue'
import TechStack from '@/components/portal/TechStack.vue'
import PortalFooter from '@/components/portal/PortalFooter.vue'
import { useReveal } from '@/composables/useReveal'
import { useSystemHealth } from '@/composables/useSystemHealth'

const pageRef = ref(null)
const { systemHealth, serviceHealth } = useSystemHealth()
useReveal(pageRef)
</script>

<style scoped>
.landing-page {
  background: var(--portal-page-bg);
}

.first-fold {
  min-height: 100vh;
  min-height: 100dvh;
  display: flex;
  flex-direction: column;
  position: relative;
  background: var(--hero-bg, #14161b);
}
</style>
