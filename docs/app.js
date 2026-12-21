const MODULES = {
  terminal: {
    img: 'assets/showcase-terminal.png',
    alt: 'Armacy Ubuntu proot zsh shell with Omarchy Waybar',
    badge: '[0:term]',
    title: 'Full Ubuntu proot shell with Omarchy Waybar',
    desc: 'Run standard Linux CLI tools, zsh, Node.js, Python, and Git inside an isolated arm64 sandbox without root. Custom wallpapers, opacity, blur, and Termux extra-keys work together seamlessly.',
    points: [
      'Multi-session tabs with persistent background processes',
      'Full hardware keyboard shortcuts & mouse support',
      'Dynamic border radius & translucency from Omarchy themes',
    ],
  },
  tiling: {
    img: 'assets/showcase-tiling.png',
    alt: 'Armacy tiling window system launcher',
    badge: '[+tile]',
    title: 'Hyprland-inspired window tiling on Android',
    desc: 'Tap +tile in the Waybar to open the tiling launcher. Tile Terminal, Files, Editor, Build, and Design side-by-side or stacked, just like a desktop tiling window manager.',
    points: [
      'Tile any workspace module next to your shell',
      'Live split ratios and quick pane switching',
      'Single-row Waybar & desktop gaps in landscape mode',
    ],
  },
  home: {
    img: 'assets/showcase-home.png',
    alt: 'Armacy workspace home with GitHub Trending widget',
    badge: '[1:home]',
    title: 'Projects, app shortcuts & live OWL widgets',
    desc: 'Manage detected Android and Linux projects, launch pinned apps, and pin live interactive OWL widgets like GitHub Trending directly onto your home workspace.',
    points: [
      'Auto-detects project roots & Gradle modules',
      'Interactive OWL widget runtime from OmaLauncher',
      'Refresh, edit, or remove widgets in one tap',
    ],
  },
  widgetsStore: {
    img: 'assets/showcase-widgets-store.png',
    alt: 'Armacy Widgets Store with 545+ OWL widgets',
    badge: '[widgets store]',
    title: '545+ community OWL widgets & mini-apps',
    desc: 'Search and install hundreds of interactive widgets and OWL mini-apps—clocks, weather boards, media players, dev monitors, and games—without leaving Armacy.',
    points: [
      '545+ installable widgets categorized by role',
      'Runs natively inside the embedded OWL canvas engine',
      'Filter by dev, drawer, finance, fun, games, or home',
    ],
  },
  apps: {
    img: 'assets/showcase-apps.png',
    alt: 'Armacy Apps launcher with linux commands, ollama, and omagit',
    badge: '[6:apps]',
    title: 'TUI & X11/GUI application launcher',
    desc: 'Pin your favorite terminal utilities (ollama, omagit, linux commands) or Linux GUI/X11 apps into a fast searchable launcher.',
    points: [
      'Custom TUI & GUI app entries with icon & exec command',
      'Tap to launch in a dedicated session, hold to configure',
      'Built-in X11/VNC display integration for Linux GUI apps',
    ],
  },
  terminalStore: {
    img: 'assets/showcase-terminal-store.png',
    alt: 'Armacy Terminal Store for apt CLI packages',
    badge: '[terminal store]',
    title: 'One-tap Ubuntu apt package store',
    desc: 'Discover, search, and install essential Linux CLI/TUI tools like btop++, htop, ncdu, fastfetch, ranger, and Midnight Commander directly from the UI.',
    points: [
      'Direct apt search & one-tap package installation',
      'Curated sys, files, edit, dev, and web categories',
      'Zero manual typing required to bootstrap your Linux box',
    ],
  },
  themesPage: {
    img: 'assets/showcase-themes-page.png',
    alt: 'Armacy Theme Studio with live preview, wallpapers, opacity and blur',
    badge: '[theme studio]',
    title: 'Live Theme Studio with wallpaper, opacity & blur',
    desc: 'Preview terminal colors in real time, pick bundled theme wallpapers or any image from your device gallery, and tune background opacity and wallpaper blur.',
    points: [
      'Supports Omarchy colors.toml, alacritty, kitty & ghostty',
      'Reads hyprland.conf rounding & border_size tokens',
      'Writes ~/.config/omarchy/current/ symlinks for Linux CLI',
    ],
  },
  omarchyStore: {
    img: 'assets/showcase-store.png',
    alt: 'Omarchy Theme Store inside Armacy',
    badge: '[omarchy store]',
    title: 'Browse & install Omarchy themes from GitHub',
    desc: 'Explore the curated Omarchy theme marketplace inside Armacy or paste any GitHub theme URL to download its palette, terminal config, and wallpapers automatically.',
    points: [
      'Paginated marketplace with color swatches & previews',
      'Instant theme switching via OMARCHY // STYLE',
      'Per-theme wallpaper carousel support',
    ],
  },
  clock: {
    img: 'assets/showcase-clock.png',
    alt: 'Waybar clock popup with calendar and Linux notifications',
    badge: '[clock & notify]',
    title: 'Waybar clock, calendar & Linux notify-send',
    desc: 'Tap the Waybar clock to open the Omarchy calendar and two-tab notification center. Linux notify-send calls are bridged straight from proot via UrlBridge.',
    points: [
      'Real-time Gradle build status & process alerts',
      'Full Linux notify-send bridge from Ubuntu shell',
      'Interactive monthly calendar navigation',
    ],
  },
  files: {
    img: 'assets/showcase-files.png',
    alt: 'Armacy File Explorer with quick path chips and servers',
    badge: '[2:files]',
    title: 'File explorer, ZIP backup & local servers',
    desc: 'Jump between sdcard, project roots, Linux /, and ~/.config with one tap. Start Node :3000 or Python HTTP :8080 servers, compress folders to ZIP, or open files in the editor.',
    points: [
      'One-tap > cd here and folder ZIP backups',
      'Context menu for Python, Bash, Node.js & HTML WebView',
      'Quick path chips for Android & Ubuntu filesystems',
    ],
  },
  build: {
    img: 'assets/showcase-build.png',
    alt: 'Armacy Android Gradle Build Studio',
    badge: '[4:build]',
    title: 'Compile, sign & inspect Android APKs on device',
    desc: 'Create new Android projects from templates, run Debug/Release/AAB builds, monitor Gradle cache storage, and stream real-time compilation logs.',
    points: [
      'Create, backup (ZIP), and restore Android projects',
      'Automatic Gradle cache budget & cleaner (2.50 GB cap)',
      'Instant APK install & AI error diagnostics',
    ],
  },
  design: {
    img: 'assets/showcase-design.png',
    alt: 'Armacy Design Studio for Android XML layouts',
    badge: '[5:design]',
    title: 'Android XML layout preview & property inspector',
    desc: 'Switch between visual Design preview, XML source code, and live component tree/property inspector without leaving your mobile workstation.',
    points: [
      'Interactive component tree & attribute editor',
      'Live XML preview with auto-reload on file changes',
      'Edit properties and write clean XML back to disk',
    ],
  },
  devtools: {
    img: 'assets/showcase-devtools.png',
    alt: 'Armacy DevTools with sysmon, skills, and 15 AI agents',
    badge: '[8:devtools]',
    title: 'System monitor, SDK toolchain & 15 AI agents',
    desc: 'Monitor ARM64 CPU, RAM, and storage in real time, configure JDK/Android SDK/NDK/CMake, create AI skills, and launch 15 integrated coding agents like OpenCode and Claude.',
    points: [
      'Real-time Linux sysmon + Gradle storage telemetry',
      'One-tap SDK, NDK, CMake & ADB setup',
      '15 coding agents & 16 pre-built skills ready to run',
    ],
  },
  settings: {
    img: 'assets/showcase-settings.png',
    alt: 'Armacy Settings with full workspace ZIP backup',
    badge: '[settings]',
    title: 'Full workspace export & import (ZIP)',
    desc: 'Back up your entire Armacy setup—settings, Omarchy themes, OWL widgets, apps, skills, zsh config, and projects—into a single portable ZIP archive.',
    points: [
      'One-tap full workspace ZIP export & restore',
      'Pure black AMOLED & Material You theme modes',
      'Customizable keybindings & Termux extra-keys',
    ],
  },
};

const tabs = document.querySelectorAll('.mod-tab');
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

    imgEl.src = data.img;
    imgEl.alt = data.alt;
    badgeEl.textContent = data.badge;
    titleEl.textContent = data.title;
    descEl.textContent = data.desc;
    pointsEl.innerHTML = data.points.map((p) => `<li>${p}</li>`).join('');
  });
});

const lightbox = document.getElementById('lightbox');
const lightboxImg = document.getElementById('lightbox-img');
const lightboxCaption = document.getElementById('lightbox-caption');
const lightboxClose = document.getElementById('lightbox-close');

document.querySelectorAll('.screen-card').forEach((card) => {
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
  if (e.key === 'Escape' && !lightbox.hidden) closeLightbox();
});
