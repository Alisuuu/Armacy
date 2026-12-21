const MODULES = {
  terminal: {
    img: 'assets/showcase-terminal.webp',
    alt: 'Armacy Ubuntu proot zsh shell with Omarchy Waybar',
    badge: '0:term',
    title: 'Full Ubuntu proot shell with Omarchy Waybar',
    desc: 'Run standard Linux CLI tools, zsh, Node.js, Python, and Git inside an isolated arm64 sandbox without root. Custom wallpapers, opacity, blur, and Termux extra-keys work together seamlessly.',
    points: [
      'Multi-session tabs with persistent background processes',
      'Full hardware keyboard shortcuts and mouse support',
      'Dynamic border radius and translucency from Omarchy themes',
    ],
  },
  tiling: {
    img: 'assets/showcase-tiling.webp',
    alt: 'Armacy tiling window system launcher',
    badge: '+tile',
    title: 'Hyprland-inspired window tiling on Android',
    desc: 'Tap +tile in the Waybar to open the tiling launcher. Tile Terminal, Files, Editor, Build, and Design side-by-side or stacked, just like a desktop tiling window manager.',
    points: [
      'Tile any workspace module next to your shell',
      'Live split ratios and quick pane switching',
      'Single-row Waybar and desktop gaps in landscape mode',
    ],
  },
  home: {
    img: 'assets/showcase-home.webp',
    alt: 'Armacy workspace home with GitHub Trending widget',
    badge: '1:home',
    title: 'Projects, app shortcuts & live OWL widgets',
    desc: 'Manage detected Android and Linux projects, launch pinned apps, and pin live interactive OWL widgets like GitHub Trending directly onto your home workspace.',
    points: [
      'Auto-detects project roots and Gradle modules',
      'Interactive OWL widget runtime from OmaLauncher',
      'Refresh, edit, or remove widgets in one tap',
    ],
  },
  widgetsStore: {
    img: 'assets/showcase-widgets-store.webp',
    alt: 'Armacy Widgets Store with 545+ OWL widgets',
    badge: 'Widgets Store',
    title: '545+ community OWL widgets & mini-apps',
    desc: 'Search and install hundreds of interactive widgets and OWL mini-apps—clocks, weather boards, media players, dev monitors, and games—without leaving Armacy.',
    points: [
      '545+ installable widgets categorized by role',
      'Runs natively inside the embedded OWL canvas engine',
      'Filter by dev, drawer, finance, fun, games, or home',
    ],
  },
  apps: {
    img: 'assets/showcase-apps.webp',
    alt: 'Armacy Apps launcher with linux commands, ollama, and omagit',
    badge: '6:apps',
    title: 'TUI & X11/GUI application launcher',
    desc: 'Pin your favorite terminal utilities (ollama, omagit, linux commands) or Linux GUI/X11 apps into a fast searchable launcher.',
    points: [
      'Custom TUI and GUI app entries with icon and exec command',
      'Tap to launch in a dedicated session, hold to configure',
      'Built-in X11/VNC display integration for Linux GUI apps',
    ],
  },
  terminalStore: {
    img: 'assets/showcase-terminal-store.webp',
    alt: 'Armacy Terminal Store for apt CLI packages',
    badge: 'Terminal Store',
    title: 'One-tap Ubuntu apt package store',
    desc: 'Discover, search, and install essential Linux CLI/TUI tools like btop++, htop, ncdu, fastfetch, ranger, and Midnight Commander directly from the UI.',
    points: [
      'Direct apt search and one-tap package installation',
      'Curated sys, files, edit, dev, and web categories',
      'Zero manual typing required to bootstrap your Linux box',
    ],
  },
  themesPage: {
    img: 'assets/showcase-themes-page.webp',
    alt: 'Armacy Theme Studio with live preview, wallpapers, opacity and blur',
    badge: 'Theme Studio',
    title: 'Live Theme Studio with wallpaper, opacity & blur',
    desc: 'Preview terminal colors in real time, pick bundled theme wallpapers or any image from your device gallery, and tune background opacity and wallpaper blur.',
    points: [
      'Supports Omarchy colors.toml, alacritty, kitty, and ghostty',
      'Reads hyprland.conf rounding and border_size tokens',
      'Writes ~/.config/omarchy/current/ symlinks for Linux CLI',
    ],
  },
  omarchyStore: {
    img: 'assets/showcase-store.webp',
    alt: 'Omarchy Theme Store inside Armacy',
    badge: 'Omarchy Store',
    title: 'Browse & install Omarchy themes from GitHub',
    desc: 'Explore the curated Omarchy theme marketplace inside Armacy or paste any GitHub theme URL to download its palette, terminal config, and wallpapers automatically.',
    points: [
      'Paginated marketplace with color swatches and previews',
      'Instant theme switching via quick switcher',
      'Per-theme wallpaper carousel support',
    ],
  },
  themesQuick: {
    img: 'assets/showcase-themes.webp',
    alt: 'Omarchy quick theme and wallpaper switcher',
    badge: 'Quick Switcher',
    title: 'Instant theme and wallpaper switcher',
    desc: 'Open the style switcher from the Waybar at any time to filter installed themes, swap wallpapers, or jump into Theme Studio.',
    points: [
      'Shows live palette swatches and wallpaper counts',
      'Instant apply without restarting terminal sessions',
      'Keyboard-friendly filtering',
    ],
  },
  clock: {
    img: 'assets/showcase-clock.webp',
    alt: 'Waybar clock popup with calendar and Linux notifications',
    badge: 'Clock & Notify',
    title: 'Waybar clock, calendar & Linux notify-send',
    desc: 'Tap the Waybar clock to open the Omarchy calendar and two-tab notification center. Linux notify-send calls are bridged straight from proot via UrlBridge.',
    points: [
      'Real-time Gradle build status and process alerts',
      'Full Linux notify-send bridge from Ubuntu shell',
      'Interactive monthly calendar navigation',
    ],
  },
  files: {
    img: 'assets/showcase-files.webp',
    alt: 'Armacy File Explorer with quick path chips and servers',
    badge: '2:files',
    title: 'File explorer, ZIP backup & local servers',
    desc: 'Jump between sdcard, project roots, Linux /, and ~/.config with one tap. Start Node :3000 or Python HTTP :8080 servers, compress folders to ZIP, or open files in the editor.',
    points: [
      'One-tap cd here and folder ZIP backups',
      'Context menu for Python, Bash, Node.js, and HTML WebView',
      'Quick path chips for Android and Ubuntu filesystems',
    ],
  },
  build: {
    img: 'assets/showcase-build.webp',
    alt: 'Armacy Android Gradle Build Studio',
    badge: '4:build',
    title: 'Compile, sign & inspect Android APKs on device',
    desc: 'Create new Android projects from templates, run Debug/Release/AAB builds, monitor Gradle cache storage, and stream real-time compilation logs.',
    points: [
      'Create, backup (ZIP), and restore Android projects',
      'Automatic Gradle cache budget and cleaner',
      'Instant APK install and AI error diagnostics',
    ],
  },
  design: {
    img: 'assets/showcase-design.webp',
    alt: 'Armacy Design Studio for Android XML layouts',
    badge: '5:design',
    title: 'Android XML layout preview & property inspector',
    desc: 'Switch between visual Design preview, XML source code, and live component tree/property inspector without leaving your mobile workstation.',
    points: [
      'Interactive component tree and attribute editor',
      'Live XML preview with auto-reload on file changes',
      'Edit properties and write clean XML back to disk',
    ],
  },
  devtools: {
    img: 'assets/showcase-devtools.webp',
    alt: 'Armacy DevTools with sysmon, skills, and 15 AI agents',
    badge: '8:devtools',
    title: 'System monitor, SDK toolchain & 15 AI agents',
    desc: 'Monitor ARM64 CPU, RAM, and storage in real time, configure JDK/Android SDK/NDK/CMake, create AI skills, and launch 15 integrated coding agents like OpenCode and Claude.',
    points: [
      'Real-time Linux sysmon and Gradle storage telemetry',
      'One-tap SDK, NDK, CMake, and ADB setup',
      '15 coding agents and 16 pre-built skills ready to run',
    ],
  },
  settings: {
    img: 'assets/showcase-settings.webp',
    alt: 'Armacy Settings with full workspace ZIP backup',
    badge: 'Settings',
    title: 'Full workspace export & import (ZIP)',
    desc: 'Back up your entire Armacy setup—settings, Omarchy themes, OWL widgets, apps, skills, zsh config, and projects—into a single portable ZIP archive.',
    points: [
      'One-tap full workspace ZIP export and restore',
      'Pure black AMOLED and Material You theme modes',
      'Customizable keybindings and Termux extra-keys',
    ],
  },
};

// Interactive Workspace Switcher
const tabs = document.querySelectorAll('.ws-tab');
const imgEl = document.getElementById('stage-img');
const badgeEl = document.getElementById('stage-badge');
const titleEl = document.getElementById('stage-title');
const descEl = document.getElementById('stage-desc');
const pointsEl = document.getElementById('stage-points');

tabs.forEach((btn) => {
  btn.addEventListener('click', () => {
    const data = MODULES[btn.dataset.key];
    if (!data) return;

    tabs.forEach((b) => {
      b.classList.remove('is-active');
      b.setAttribute('aria-selected', 'false');
    });
    btn.classList.add('is-active');
    btn.setAttribute('aria-selected', 'true');

    imgEl.style.opacity = '0.35';
    setTimeout(() => {
      imgEl.src = data.img;
      imgEl.alt = data.alt;
      imgEl.style.opacity = '1';
    }, 90);

    badgeEl.textContent = data.badge;
    titleEl.textContent = data.title;
    descEl.textContent = data.desc;
    pointsEl.innerHTML = data.points.map((p) => `<li>${p}</li>`).join('');
  });
});

// Gallery Category Filter & Carousel Controls
const filterBtns = document.querySelectorAll('.filter-pill');
const cards = document.querySelectorAll('.screen-card');
const galleryGrid = document.querySelector('.gallery-grid');
const carPrev = document.getElementById('car-prev');
const carNext = document.getElementById('car-next');
const carPos = document.getElementById('car-pos');

function updateCarouselCounter() {
  if (!galleryGrid || !carPos) return;
  const visible = Array.from(cards).filter((c) => !c.hidden);
  const total = visible.length;
  if (!total) {
    carPos.textContent = '00 / 00';
    return;
  }
  const cardW = visible[0].offsetWidth + 16;
  const idx = Math.min(total, Math.max(1, Math.round(galleryGrid.scrollLeft / cardW) + 1));
  carPos.textContent = `${String(idx).padStart(2, '0')} / ${String(total).padStart(2, '0')}`;
}

carPrev?.addEventListener('click', () => {
  if (!galleryGrid) return;
  galleryGrid.scrollBy({ left: -Math.max(240, galleryGrid.clientWidth * 0.75), behavior: 'smooth' });
});

carNext?.addEventListener('click', () => {
  if (!galleryGrid) return;
  galleryGrid.scrollBy({ left: Math.max(240, galleryGrid.clientWidth * 0.75), behavior: 'smooth' });
});

galleryGrid?.addEventListener('scroll', () => {
  window.requestAnimationFrame(updateCarouselCounter);
});

filterBtns.forEach((btn) => {
  btn.addEventListener('click', () => {
    const filter = btn.dataset.filter;
    filterBtns.forEach((b) => b.classList.remove('is-active'));
    btn.classList.add('is-active');

    cards.forEach((card) => {
      card.hidden = filter !== 'all' && card.dataset.cat !== filter;
    });
    if (galleryGrid) galleryGrid.scrollTo({ left: 0, behavior: 'smooth' });
    updateCarouselCounter();
  });
});

updateCarouselCounter();

// Lightbox
const lightbox = document.getElementById('lightbox');
const lightboxImg = document.getElementById('lightbox-img');
const lightboxCaption = document.getElementById('lightbox-caption');
const lightboxClose = document.getElementById('lightbox-close');

cards.forEach((card) => {
  card.addEventListener('click', () => {
    lightboxImg.src = card.dataset.full;
    lightboxImg.alt = card.querySelector('img').alt;
    lightboxCaption.textContent = card.dataset.caption;
    lightbox.hidden = false;
  });
});

function closeLightbox() {
  lightbox.hidden = true;
  lightboxImg.src = '';
}

lightboxClose.addEventListener('click', closeLightbox);
lightbox.addEventListener('click', (e) => {
  if (e.target === lightbox) closeLightbox();
});
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape' && !lightbox.hidden) {
    closeLightbox();
    return;
  }
  if (!lightbox.hidden) return;
  if (e.key === 'ArrowDown' || e.key === 'j' || e.key === 'ArrowUp' || e.key === 'k') {
    const active = document.activeElement;
    if (active && (active.tagName === 'INPUT' || active.tagName === 'TEXTAREA')) return;
    const list = Array.from(tabs);
    const idx = list.findIndex((t) => t.classList.contains('is-active'));
    if (idx === -1) return;
    if (e.key === 'ArrowDown' || e.key === 'j') {
      const next = list[(idx + 1) % list.length];
      next.click();
    } else if (e.key === 'ArrowUp' || e.key === 'k') {
      const prev = list[(idx - 1 + list.length) % list.length];
      prev.click();
    }
  }
});

// Scroll Reveal Choreography
const observer = new IntersectionObserver(
  (entries) => {
    entries.forEach((entry) => {
      if (entry.isIntersecting) {
        entry.target.classList.add('is-visible');
        observer.unobserve(entry.target);
      }
    });
  },
  { threshold: 0.08 }
);

document.querySelectorAll('.reveal').forEach((el) => observer.observe(el));

// Topbar Scroll-Spy
const navLinks = document.querySelectorAll('.tui-nav a');
const spySections = ['top', 'bento', 'workspace', 'gallery', 'credits']
  .map((id) => document.getElementById(id))
  .filter(Boolean);

const spyObserver = new IntersectionObserver(
  (entries) => {
    entries.forEach((entry) => {
      if (entry.isIntersecting) {
        const id = entry.target.id;
        navLinks.forEach((a) => {
          a.classList.toggle('is-active', a.getAttribute('href') === `#${id}`);
        });
      }
    });
  },
  { rootMargin: '-35% 0px -55% 0px' }
);

spySections.forEach((sec) => spyObserver.observe(sec));

// Live Waybar Clock
const clockEl = document.getElementById('live-clock');
function updateClock() {
  if (!clockEl) return;
  const now = new Date();
  clockEl.textContent = now.toTimeString().slice(0, 8) + ' · proot';
}
updateClock();
setInterval(updateClock, 1000);

// Live Typing Terminal Prompt
const typedEl = document.getElementById('typed-cmd');
const CMDS = [
  'neofetch --waybar --tiling',
  'omarchy theme install akane',
  '+tile --split editor build',
  'owl widgets --count 545',
  'gradle assembleDebug --live',
];
let cmdIdx = 0;
let charIdx = CMDS[0].length;
let deleting = true;

function tickType() {
  if (!typedEl || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const current = CMDS[cmdIdx];
  if (deleting) {
    charIdx--;
    typedEl.textContent = current.slice(0, charIdx);
    if (charIdx <= 0) {
      deleting = false;
      cmdIdx = (cmdIdx + 1) % CMDS.length;
      setTimeout(tickType, 350);
      return;
    }
    setTimeout(tickType, 28);
  } else {
    charIdx++;
    typedEl.textContent = current.slice(0, charIdx);
    if (charIdx >= current.length) {
      deleting = true;
      setTimeout(tickType, 2100);
      return;
    }
    setTimeout(tickType, 52);
  }
}
setTimeout(tickType, 2000);

// TUI Command Palette (Ctrl+K)
const cmdModal = document.getElementById('cmd-modal');
const cmdTrigger = document.getElementById('cmd-trigger');
const cmdClose = document.getElementById('cmd-close');
const cmdInput = document.getElementById('cmd-input');
const cmdResults = document.getElementById('cmd-results');

function renderCmdResults(query = '') {
  if (!cmdResults) return;
  const q = query.trim().toLowerCase();
  const entries = Object.entries(MODULES).filter(
    ([k, v]) => !q || k.toLowerCase().includes(q) || v.title.toLowerCase().includes(q) || v.badge.toLowerCase().includes(q)
  );
  cmdResults.innerHTML = entries
    .map(
      ([k, v]) =>
        `<button class="cmd-item" type="button" data-key="${k}"><span>&gt; ${v.title}</span><span>[${v.badge}]</span></button>`
    )
    .join('');

  cmdResults.querySelectorAll('.cmd-item').forEach((item) => {
    item.addEventListener('click', () => {
      const targetTab = document.querySelector(`.ws-tab[data-key="${item.dataset.key}"]`);
      if (targetTab) {
        targetTab.click();
        document.getElementById('workspace')?.scrollIntoView({ behavior: 'smooth' });
      }
      closeCmdModal();
    });
  });
}

function openCmdModal() {
  if (!cmdModal) return;
  cmdModal.hidden = false;
  if (cmdInput) {
    cmdInput.value = '';
    renderCmdResults('');
    cmdInput.focus();
  }
}

function closeCmdModal() {
  if (cmdModal) cmdModal.hidden = true;
}

cmdTrigger?.addEventListener('click', openCmdModal);
cmdClose?.addEventListener('click', closeCmdModal);
cmdModal?.addEventListener('click', (e) => {
  if (e.target === cmdModal) closeCmdModal();
});
cmdInput?.addEventListener('input', (e) => renderCmdResults(e.target.value));

document.addEventListener('keydown', (e) => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
    e.preventDefault();
    if (cmdModal && !cmdModal.hidden) closeCmdModal();
    else openCmdModal();
  } else if (e.key === 'Escape' && cmdModal && !cmdModal.hidden) {
    closeCmdModal();
  }
});
