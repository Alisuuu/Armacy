# Design System: Armacy Showcase

## 1. Visual Theme & Atmosphere
A restrained, high-craft workstation showcase inspired by Omarchy's Waybar and Armacy's dark terminal workspace. Balanced density (5/10), offset asymmetric layouts (8/10 variance), and fluid CSS transitions (6/10 motion). Clinical yet warm — like a bespoke Linux desktop studio.

## 2. Color Palette & Roles
- **Obsidian Canvas** (`#09090B`) — Primary page background (never `#000000`)
- **Panel Surface** (`#111115`) — Elevated structural panels and window frames
- **Elevated Tile** (`#18181F`) — Interactive hover and active tab surfaces
- **Chalk Ink** (`#F4F4F5`) — Primary headlines and high-contrast text
- **Muted Zinc** (`#A1A1AA`) — Body copy, descriptions, and secondary metadata
- **Hairline Border** (`rgba(255, 255, 255, 0.09)`) — 1px structural dividers
- **Muted Coral** (`#D96B84`) — Single calibrated accent (saturation < 80%) for primary CTA, active Waybar indicators, and focus states

## 3. Typography Rules
- **Display & Body:** `Outfit` — Track-tight headings (`clamp()`), relaxed 1.6 leading, 65ch max-width
- **Technical / Waybar:** `JetBrains Mono` — For workspace pills, status indicators, and metadata
- **Banned:** `Inter`, generic serif fonts, `LABEL // YEAR` formatting

## 4. Component Stylings
- **Buttons:** Tactile `-1px` active translate, zero outer neon glow, `44px` minimum touch target. Single primary CTA in Hero.
- **Containers:** Crisp `1px` borders with `6px` subtle radius or sharp `2px` architectural edges, tinted shadows, no overlapping elements.
- **Navigation:** Sticky Waybar with Armacy's official icon, workspace links, and GitHub CTA.

## 5. Layout Principles
- Asymmetric split Hero (left copy, right portrait phone showcase).
- 2-column Zig-Zag deep-dives for core pillars (Ubuntu + Tiling, Widgets + Apps, Themes + Store, Build + Design + DevTools).
- Interactive module explorer + portrait gallery with lightbox.
- Strict `< 768px` single-column collapse with zero horizontal scroll.
