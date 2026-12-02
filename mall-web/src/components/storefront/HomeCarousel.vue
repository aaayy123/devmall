<script setup lang="ts">
import { computed, ref, useTemplateRef, watch } from 'vue'
import type { RouteLocationRaw } from 'vue-router'
import { useDocumentVisibility, useIntervalFn, usePreferredReducedMotion } from '@vueuse/core'

import { banners, type ProductArt } from '@/data/storefront'
import ProductIllustration from './ProductIllustration.vue'
import StoreIcon from './StoreIcon.vue'

const catalog = { name: 'home', hash: '#catalog' } as const
interface Slide { id:string; theme:string; art:ProductArt; kicker:string; title:string; description:string; label:string; detail:string; action:string; to:RouteLocationRaw }
const fallback:Slide={id:'welcome', theme:'mint', art:'headphones', kicker:'DevMall', title:'给日常一点新鲜感',
  description:'在商城逛逛，找到适合你的日常好物。', label:'DevMall', detail:'探索桌面商城', action:'看看商品', to:catalog}
const slides=computed<Slide[]>(()=>banners.length?banners.map((b,i)=>({
  id:b.id, theme:['mint','blue','neutral'][i%3]??'mint', art:(['headphones','keyboard','watch'] as const)[i%3]??'speaker',
  kicker:'活动推荐', title:b.title, description:b.subtitle, label:'DevMall', detail:b.title, action:'浏览活动',
  to:i===2?{name:'flash-sales'}:(b.linkPath.startsWith('/?collection=new')?{...catalog,query:{collection:'new'}}:catalog),
})):[fallback])

const carousel = useTemplateRef<HTMLElement>('carousel')
const pageVisibility = useDocumentVisibility()
const motionPreference = usePreferredReducedMotion()
const autoplayOverride = ref<boolean | null>(null)
const autoplayEnabled = computed(
  () => autoplayOverride.value ?? motionPreference.value !== 'reduce',
)
const activeIndex = ref(0)
const direction = ref<'next' | 'prev'>('next')
const announcement = ref('')
const active = computed(() => slides.value[activeIndex.value] ?? slides.value[0] ?? fallback)

const { pause, resume } = useIntervalFn(advanceAutomatically, 6_000, { immediate: false })
watch([autoplayEnabled, pageVisibility, () => slides.value.length], restartAutoplay, { immediate: true })

function restartAutoplay() {
  pause()
  // The embedded preview may show only a slice of the banner. Clipping and mouse hover
  // should not prevent rotation, but the background tab should not run the timer.
  if (autoplayEnabled.value && pageVisibility.value === 'visible' && slides.value.length > 1) resume()
}

function advanceAutomatically() {
  // Don't replace a link a keyboard user is about to activate.
  const focused = document.activeElement
  if (
    focused?.matches(':focus-visible') &&
    focused.closest('.feature-slide')?.parentElement === carousel.value
  ) {
    return
  }
  select(activeIndex.value + 1, false)
}

function select(index: number, announce = true) {
  const normalized = (index + slides.value.length) % slides.value.length
  if (activeIndex.value !== normalized) {
    direction.value = index > activeIndex.value ? 'next' : 'prev'
    activeIndex.value = normalized
    if (announce) announcement.value = `第 ${normalized + 1} 张：${active.value.title}`
  }
  if (announce) restartAutoplay()
}

function hideOutgoingSlide(element: Element) {
  element.setAttribute('inert', '')
  element.setAttribute('aria-hidden', 'true')
}
</script>

<template>
  <section
    ref="carousel"
    class="feature-carousel"
    :class="`theme-${active.theme}`"
    aria-label="首页推荐"
    aria-roledescription="轮播"
  >
    <Transition :name="`carousel-${direction}`" @before-leave="hideOutgoingSlide">
      <div :key="active.id" class="feature-slide" :class="`theme-${active.theme}`">
        <div class="feature-copy">
          <div class="feature-kicker"><StoreIcon name="sparkle" />{{ active.kicker }}</div>
          <h1>{{ active.title }}</h1>
          <p>{{ active.description }}</p>
          <div class="feature-actions">
            <RouterLink :to="active.to" class="feature-primary">{{ active.action }}</RouterLink>
            <RouterLink :to="catalog" class="feature-secondary">全部商品</RouterLink>
          </div>
        </div>

        <div class="feature-visual" aria-hidden="true">
          <div class="orbit orbit-outer"></div>
          <div class="orbit orbit-inner"></div>
          <span class="feature-wordmark">{{ active.label.toUpperCase() }}</span>
          <ProductIllustration :key="active.id" :art="active.art" class="feature-artwork" />
          <div class="feature-caption">
            <span class="caption-dot"></span>
            <div>
              <strong>{{ active.label }}</strong>
              <small>{{ active.detail }}</small>
            </div>
          </div>
        </div>
      </div>
    </Transition>

    <div
      class="carousel-controls"
      role="group"
      aria-label="轮播控制"
      @keydown.left.prevent="select(activeIndex - 1)"
      @keydown.right.prevent="select(activeIndex + 1)"
    >
      <button
        type="button"
        class="control-button rotation-control"
        :aria-label="autoplayEnabled ? '暂停自动轮播' : '开启自动轮播'"
        :title="autoplayEnabled ? '暂停自动轮播' : '开启自动轮播'"
        @click="autoplayOverride = !autoplayEnabled"
      >
        <svg viewBox="0 0 20 20" fill="currentColor" aria-hidden="true">
          <path v-if="!autoplayEnabled" d="M7 4.5v11l8-5.5z" />
          <path v-else d="M6 5h2.5v10H6zM11.5 5H14v10h-2.5z" />
        </svg>
      </button>
      <button
        type="button"
        class="control-button"
        title="上一张"
        aria-label="上一张"
        @click="select(activeIndex - 1)"
      >
        <svg viewBox="0 0 20 20" fill="none" aria-hidden="true">
          <path
            d="m12 5-5 5 5 5"
            stroke="currentColor"
            stroke-width="1.6"
            stroke-linecap="round"
            stroke-linejoin="round"
          />
        </svg>
      </button>
      <div class="slide-picker">
        <button
          v-for="(slide, index) in slides"
          :key="slide.id"
          type="button"
          class="slide-dot"
          :aria-label="`第 ${index + 1} 张：${slide.kicker}`"
          :aria-current="index === activeIndex ? 'true' : undefined"
          @click="select(index)"
        ></button>
      </div>
      <button
        type="button"
        class="control-button"
        title="下一张"
        aria-label="下一张"
        @click="select(activeIndex + 1)"
      >
        <svg viewBox="0 0 20 20" fill="none" aria-hidden="true">
          <path
            d="m8 5 5 5-5 5"
            stroke="currentColor"
            stroke-width="1.6"
            stroke-linecap="round"
            stroke-linejoin="round"
          />
        </svg>
      </button>
    </div>
    <span class="sr-only" role="status">{{ announcement }}</span>
  </section>
</template>

<style scoped lang="less">
.feature-carousel,
.feature-slide {
  --feature-wash: var(--mall-success-tint);
  --feature-line: var(--mall-success-border);
  --feature-ink: var(--mall-success-text);
  --feature-watermark: #1a7f371e;
}

.feature-carousel {
  position: relative;
  display: grid;
  min-width: 0;
  min-height: 366px;
  overflow: hidden;
  isolation: isolate;
  border-radius: 18px;
}

.feature-slide {
  position: relative;
  display: grid;
  grid-area: 1 / 1;
  grid-template-columns: 53% 47%;
  align-items: center;
  min-width: 0;
  min-height: inherit;
  border: 1px solid var(--feature-line);
  border-radius: inherit;
  background: linear-gradient(116deg, var(--mall-surface) 10%, var(--feature-wash) 100%);
}

.theme-blue {
  --feature-wash: var(--mall-tint);
  --feature-line: var(--mall-accent-border);
  --feature-ink: var(--mall-accent);
  --feature-watermark: #0969da1a;
}

.theme-neutral {
  --feature-wash: #e6eaef;
  --feature-line: var(--mall-border);
  --feature-ink: #424a53;
  --feature-watermark: #59636e20;
}

@media (prefers-reduced-motion: no-preference) {
  .carousel-next-enter-active,
  .carousel-next-leave-active,
  .carousel-prev-enter-active,
  .carousel-prev-leave-active {
    transition: transform 420ms ease-in-out;
  }

  .carousel-next-enter-from,
  .carousel-prev-leave-to {
    transform: translateX(100%);
  }

  .carousel-prev-enter-from,
  .carousel-next-leave-to {
    transform: translateX(-100%);
  }
}

.feature-copy {
  position: relative;
  z-index: 1;
  padding: 36px 4px 80px clamp(26px, 3.5vw, 53px);
}

.feature-kicker {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  margin-bottom: 16px;
  padding: 5px 10px;
  border: 1px solid var(--feature-line);
  border-radius: 999px;
  background: var(--feature-wash);
  color: var(--feature-ink);
  font-size: 13px;
  font-weight: 680;
}

.feature-kicker svg {
  width: 14px;
  height: 14px;
}

.feature-copy h1 {
  margin: 0;
  color: var(--mall-ink);
  font-size: clamp(31px, 3.5vw, 51px);
  font-weight: 800;
  line-height: 1.15;
  letter-spacing: -0.062em;
}

.feature-copy p {
  max-width: 26em;
  margin: 15px 0 23px;
  color: var(--mall-muted);
  font-size: 16px;
  line-height: 1.7;
}

.feature-actions {
  display: flex;
  gap: 9px;
}

.feature-actions a {
  display: inline-flex;
  min-height: 40px;
  align-items: center;
  justify-content: center;
  padding: 0 15px;
  border: 1px solid var(--mall-border);
  border-radius: 8px;
  font-size: 14px;
  font-weight: 675;
  white-space: nowrap;
}

.feature-actions .feature-primary {
  border-color: var(--mall-action-border);
  background: var(--mall-action);
  color: var(--mall-on-action);

  &:hover {
    background: var(--mall-action-hover);
  }
}

.feature-secondary {
  background: var(--mall-surface);
  color: var(--mall-ink);

  &:hover {
    background: var(--mall-control-hover);
  }
}

.feature-visual {
  position: absolute;
  inset: 0 0 0 48%;
  overflow: hidden;
  background: radial-gradient(ellipse at 54% 43%, #ffffffb3, transparent 70%);
}

.orbit {
  position: absolute;
  top: 47%;
  left: 53%;
  aspect-ratio: 1;
  transform: translate(-50%, -50%);
  border: 1px solid var(--feature-line);
  border-radius: 50%;
}

.orbit-outer {
  width: min(90%, 485px);
}
.orbit-inner {
  width: min(71%, 386px);
  border-style: dashed;
}

.feature-wordmark {
  position: absolute;
  top: 45%;
  left: 53%;
  transform: translate(-50%, -50%);
  color: var(--feature-watermark);
  font-size: clamp(30px, 5.15vw, 75px);
  font-weight: 850;
  letter-spacing: -0.075em;
  white-space: nowrap;
}

.feature-artwork {
  position: absolute;
  top: 47%;
  left: 53%;
  width: min(100%, 414px);
  height: 91%;
  transform: translate(-50%, -50%);
  filter: drop-shadow(0 9px 16px #1f23282b);
}

.feature-caption {
  position: absolute;
  right: 20px;
  bottom: 18px;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 8px 12px;
  border: 1px solid var(--feature-line);
  border-radius: 9px;
  background: #ffffffd6;
}

.caption-dot {
  width: 9px;
  height: 9px;
  border: 2px solid var(--feature-ink);
  border-radius: 50%;
}
.feature-caption strong,
.feature-caption small {
  display: block;
}
.feature-caption strong {
  font-size: 14px;
}
.feature-caption small {
  margin-top: 2px;
  color: var(--mall-muted);
  font-size: 12px;
}

.carousel-controls {
  position: absolute;
  z-index: 2;
  bottom: 21px;
  left: clamp(26px, 3.5vw, 53px);
  display: flex;
  align-items: center;
  gap: 7px;
}

.control-button {
  display: grid;
  width: 30px;
  height: 30px;
  place-items: center;
  border: 1px solid var(--mall-border);
  border-radius: 8px;
  background: var(--mall-surface);
  color: var(--mall-ink);

  &:hover {
    background: var(--mall-control-hover);
  }
}

.control-button svg {
  width: 17px;
  height: 17px;
}
.rotation-control {
  margin-right: 5px;
}
.slide-picker {
  display: flex;
  align-items: center;
  gap: 2px;
}

.slide-dot {
  display: grid;
  width: 24px;
  height: 30px;
  place-items: center;
  border-radius: 7px;

  &::before {
    width: 7px;
    height: 7px;
    border: 1px solid var(--mall-muted);
    border-radius: 999px;
    content: '';
  }
  &:hover::before {
    background: var(--mall-muted);
  }
  &[aria-current='true']::before {
    width: 16px;
    border-color: var(--feature-ink);
    background: var(--feature-ink);
  }
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
}
</style>
