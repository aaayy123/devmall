<script setup lang="ts">
import { useId } from 'vue'
import type { ProductArt } from '@/data/storefront'

defineProps<{ art: ProductArt }>()
const id = useId()
const gradient = (name: string) => `url(#${id}-${name})`
</script>

<template>
  <svg viewBox="0 0 440 320" fill="none" aria-hidden="true" focusable="false">
    <defs>
      <linearGradient :id="`${id}-shell`" x1="0%" y1="0%" x2="100%" y2="100%">
        <stop stop-color="#f6f8fa" />
        <stop offset=".28" stop-color="#c1d0d9" />
        <stop offset=".67" stop-color="#748b9a" />
        <stop offset="1" stop-color="#435966" />
      </linearGradient>
      <linearGradient :id="`${id}-soft`" x1="0%" y1="0%" x2="100%" y2="100%">
        <stop stop-color="#778b97" />
        <stop offset=".55" stop-color="#42535e" />
        <stop offset="1" stop-color="#1f2328" />
      </linearGradient>
      <linearGradient :id="`${id}-dark`" x1="0%" y1="0%" x2="100%" y2="100%">
        <stop stop-color="#39464f" />
        <stop offset=".7" stop-color="#25292e" />
        <stop offset="1" stop-color="#15191e" />
      </linearGradient>
      <linearGradient :id="`${id}-glass`" x1="0%" y1="0%" x2="100%" y2="100%">
        <stop stop-color="#2d3d47" />
        <stop offset=".55" stop-color="#20292e" />
        <stop offset="1" stop-color="#141b20" />
      </linearGradient>
      <radialGradient :id="`${id}-shadow`">
        <stop stop-color="#1f2328" stop-opacity=".44" />
        <stop offset="1" stop-color="#1f2328" stop-opacity="0" />
      </radialGradient>
      <pattern :id="`${id}-mesh`" width="5" height="5" patternUnits="userSpaceOnUse">
        <circle cx="1" cy="1" r=".9" fill="#afb8c1" fill-opacity=".63" />
        <circle cx="3.5" cy="3.5" r=".85" fill="#25292e" fill-opacity=".78" />
      </pattern>
    </defs>

    <g v-if="art === 'headphones'">
      <ellipse cx="226" cy="281" rx="142" ry="24" :fill="gradient('shadow')" />
      <g transform="rotate(11 220 160)">
        <path
          d="M92 194v-35C92 81 146 26 222 26c76 0 131 55 131 133v38"
          :stroke="gradient('dark')"
          stroke-width="29"
          stroke-linecap="round"
        />
        <path
          d="M91 188v-33C91 77 144 23 222 23c77 0 131 54 131 132v38"
          :stroke="gradient('shell')"
          stroke-width="22"
          stroke-linecap="round"
        />
        <path
          d="M116 115c14-45 53-73 105-73 53 0 90 27 105 73"
          :stroke="gradient('soft')"
          stroke-width="13"
          stroke-linecap="round"
        />
        <path
          d="M107 113c15-52 59-88 115-88 50 0 92 29 113 70"
          stroke="#e8eff3"
          stroke-opacity=".8"
          stroke-width="2"
          stroke-linecap="round"
        />
        <path
          d="M92 147v45m260-45v42"
          stroke="#e4edf2"
          stroke-opacity=".65"
          stroke-width="5"
          stroke-linecap="round"
        />
        <g transform="rotate(-13 116 212)">
          <rect x="93" y="151" width="74" height="122" rx="37" :fill="gradient('dark')" />
          <rect
            x="102"
            y="157"
            width="60"
            height="110"
            rx="30"
            :fill="gradient('soft')"
            stroke="#8fa2ae"
            stroke-opacity=".5"
            stroke-width="2"
          />
          <rect x="76" y="151" width="64" height="120" rx="32" :fill="gradient('shell')" />
          <rect
            x="80"
            y="155"
            width="53"
            height="111"
            rx="26.5"
            stroke="#e4edf2"
            stroke-opacity=".54"
            stroke-width="1.5"
          />
          <path d="M87 192v33" stroke="#8fa2ae" stroke-width="2" stroke-linecap="round" />
        </g>
        <g transform="rotate(13 328 212)">
          <rect x="280" y="151" width="76" height="122" rx="37" :fill="gradient('dark')" />
          <rect
            x="284"
            y="157"
            width="62"
            height="110"
            rx="31"
            :fill="gradient('soft')"
            stroke="#8fa2ae"
            stroke-opacity=".5"
            stroke-width="2"
          />
          <rect x="306" y="150" width="70" height="121" rx="35" :fill="gradient('shell')" />
          <rect
            x="311"
            y="155"
            width="60"
            height="111"
            rx="30"
            stroke="#e4edf2"
            stroke-opacity=".7"
            stroke-width="1.5"
          />
          <path d="M361 230v13" stroke="#42535e" stroke-width="2" stroke-linecap="round" />
          <circle cx="359" cy="247" r="1.8" fill="#aceebb" />
        </g>
      </g>
    </g>

    <g v-else-if="art === 'keyboard'" transform="rotate(-11 220 160)">
      <ellipse cx="219" cy="226" rx="184" ry="34" :fill="gradient('shadow')" />
      <rect x="46" y="111" width="348" height="125" rx="18" fill="#818b98" />
      <rect
        x="46"
        y="101"
        width="348"
        height="127"
        rx="18"
        fill="#e6eaef"
        stroke="#fff"
        stroke-width="3"
      />
      <rect x="56" y="112" width="328" height="105" rx="10" fill="#afb8c1" />
      <template v-for="row in 3" :key="row">
        <rect
          v-for="column in 12"
          :key="column"
          :x="56 + column * 25"
          :y="94 + row * 23"
          width="20"
          height="18"
          rx="3"
          :fill="row === 1 && column === 1 ? '#1f883d' : '#f6f8fa'"
          stroke="#fff"
          stroke-width=".6"
        />
      </template>
      <rect x="81" y="187" width="20" height="18" rx="3" fill="#dafbe1" />
      <rect x="106" y="187" width="20" height="18" rx="3" fill="#f6f8fa" />
      <rect x="131" y="187" width="145" height="18" rx="3" fill="#f6f8fa" />
      <rect x="281" y="187" width="20" height="18" rx="3" fill="#f6f8fa" />
      <rect x="306" y="187" width="20" height="18" rx="3" fill="#f6f8fa" />
      <rect x="331" y="187" width="45" height="18" rx="3" fill="#1f883d" />
    </g>

    <g v-else-if="art === 'watch'">
      <ellipse cx="221" cy="270" rx="98" ry="23" :fill="gradient('shadow')" />
      <g transform="rotate(16 220 160)">
        <rect x="177" y="25" width="86" height="266" rx="26" :fill="gradient('soft')" />
        <path
          d="M188 45h64m-64 10h64m-64 10h64m-64 10h64m-64 10h64"
          stroke="#afb8c1"
          stroke-opacity=".22"
        />
        <path
          d="M214 230h12m-12 13h12m-12 13h12m-12 13h12"
          stroke="#1f2328"
          stroke-width="4"
          stroke-linecap="round"
        />
        <rect x="150" y="86" width="142" height="147" rx="40" :fill="gradient('shell')" />
        <rect x="284" y="135" width="14" height="30" rx="5" fill="#818b98" />
        <rect
          x="157"
          y="93"
          width="128"
          height="133"
          rx="35"
          :fill="gradient('glass')"
          stroke="#39464f"
          stroke-width="3"
        />
        <circle
          cx="221"
          cy="159"
          r="42"
          stroke="#56d364"
          stroke-width="5"
          stroke-dasharray="187 77"
          transform="rotate(-92 221 159)"
        />
        <circle
          cx="221"
          cy="159"
          r="32"
          stroke="#79c0ff"
          stroke-width="4"
          stroke-dasharray="127 74"
          transform="rotate(-92 221 159)"
        />
        <path d="M221 140v19l13 9" stroke="#f6f8fa" stroke-width="4" stroke-linecap="round" />
        <circle cx="221" cy="159" r="3.5" fill="#fff" />
      </g>
    </g>

    <g v-else>
      <ellipse cx="221" cy="275" rx="114" ry="23" :fill="gradient('shadow')" />
      <g transform="rotate(-12 220 160)">
        <path
          d="M276 77c26-53 69-29 49 25l-14 38"
          stroke="#4b555f"
          stroke-width="8"
          stroke-linecap="round"
        />
        <path
          d="M276 77c24-52 64-30 45 23l-12 31"
          stroke="#a8b0b9"
          stroke-width="3"
          stroke-linecap="round"
        />
        <rect x="132" y="68" width="176" height="192" rx="69" :fill="gradient('dark')" />
        <rect x="127" y="62" width="176" height="191" rx="69" fill="#737d87" />
        <rect x="133" y="69" width="164" height="176" rx="63" :fill="gradient('mesh')" />
        <rect
          x="136"
          y="72"
          width="158"
          height="170"
          rx="60"
          stroke="#aeb8c2"
          stroke-opacity=".55"
        />
        <rect
          x="176"
          y="144"
          width="79"
          height="27"
          rx="9"
          fill="#323940"
          stroke="#a6adb5"
          stroke-opacity=".5"
        />
        <path
          d="M189 157h10m17-5v10m-5-5h10m13 0h8"
          stroke="#e6eaef"
          stroke-width="2.5"
          stroke-linecap="round"
        />
        <circle cx="215" cy="103" r="3" fill="#aceebb" />
      </g>
    </g>
  </svg>
</template>
