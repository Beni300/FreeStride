import { defineConfig } from 'vitepress'

export default defineConfig({
  base: '/FreeStride/',
  title: 'FreeStride',
  description: '100% Free, Local-First GPS Fitness Tracker for Android with Liquid Glass & 3D Route Flyovers',
  ignoreDeadLinks: false,
  head: [
    ['link', { rel: 'icon', type: 'image/svg+xml', href: '/FreeStride/logo.svg' }],
    ['meta', { name: 'theme-color', content: '#0E1013' }]
  ],
  themeConfig: {
    logo: '/logo.svg',
    siteTitle: 'FreeStride',
    nav: [
      { text: 'Guide', link: '/getting-started' },
      { text: 'Features', link: '/features' },
      { text: 'Screenshots', link: '/#screenshots' },
      { text: 'Releases', link: 'https://github.com/Beni300/FreeStride/releases/latest' }
    ],
    sidebar: [
      {
        text: 'Guide',
        items: [
          { text: 'Getting Started', link: '/getting-started' },
          { text: 'Features', link: '/features' }
        ]
      }
    ],
    socialLinks: [
      { icon: 'github', link: 'https://github.com/Beni300/FreeStride' }
    ],
    footer: {
      message: 'FreeStride is open-source, 100% free, and local-first. Zero required accounts, zero API keys.',
      copyright: '© FreeStride Contributors'
    }
  }
})
