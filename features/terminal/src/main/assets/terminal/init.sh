# shellcheck disable=SC2034
force_color_prompt=yes
shopt -s checkwinsize

export PATH=$HOME/.opencode/bin:$HOME/.local/bin:/bin:/sbin:/usr/bin:/usr/sbin:/usr/games:/usr/local/bin:/usr/local/sbin:$LOCAL/bin:$PATH
export SHELL="bash"

# Ubuntu-only helpers (utils.sh refuses to run inside the Android shell).
export TERMINAL_MODE=ubuntu
source "$LOCAL/bin/utils"

if [ -f "$LOCAL/.sandbox_degraded" ]; then
    warn "Running in degraded mode. Some features may not work. Please reinstall the terminal"
fi

# Set timezone
# Follow the device timezone (the app exports TZ); fall back to UTC.
CONTAINER_TIMEZONE="${TZ:-UTC}"

# Symlink /etc/localtime to the desired timezone
# Only reconfigure when the timezone actually changed — dpkg-reconfigure on
# every shell start wastes a second each time.
if [ "$(cat /etc/timezone 2>/dev/null)" != "$CONTAINER_TIMEZONE" ]; then
    ln -snf "/usr/share/zoneinfo/$CONTAINER_TIMEZONE" /etc/localtime

    # Write the timezone string to /etc/timezone
    echo "$CONTAINER_TIMEZONE" > /etc/timezone

    # Reconfigure tzdata to apply without prompts
    DEBIAN_FRONTEND=noninteractive dpkg-reconfigure -f noninteractive tzdata >/dev/null 2>&1
fi


# Auto-correcao das plataformas Android SDK (resolve android-X.0 -> android-X para Gradle)
for _sdk in "${ANDROID_HOME:-/opt/android-sdk}" /opt/android-sdk; do
    if [ -d "$_sdk/platforms" ]; then
        for _p_dot in "$_sdk/platforms"/android-*.0; do
            [ -d "$_p_dot" ] || continue
            _base_p="${_p_dot%.0}"
            _p_ver="${_base_p##*android-}"
            if [ ! -d "$_base_p" ] || [ -L "$_base_p" ] || grep -q "\.0" "$_base_p/source.properties" 2>/dev/null; then
                rm -rf "$_base_p" 2>/dev/null || true
                cp -r "$_p_dot" "$_base_p" 2>/dev/null || true
                [ -f "$_base_p/source.properties" ] && sed -i "s/AndroidVersion.ApiLevel=${_p_ver}\.0/AndroidVersion.ApiLevel=${_p_ver}/g" "$_base_p/source.properties" 2>/dev/null || true
                [ -f "$_base_p/package.xml" ] && sed -i "s/platforms;android-${_p_ver}\.0/platforms;android-${_p_ver}/g; s/<api-level>${_p_ver}\.0<\/api-level>/<api-level>${_p_ver}<\/api-level>/g" "$_base_p/package.xml" 2>/dev/null || true
            fi
        done
        break
    fi
done
unset _sdk _p_dot _base_p _p_ver

if [[ -f ~/.bashrc ]]; then
    # shellcheck disable=SC1090
    source ~/.bashrc
fi

# Prompt set AFTER ~/.bashrc so the stock Ubuntu colored prompt cannot
# override it. Plain (non-bold) 32/34 map straight to the theme palette's
# green/blue slots, so the prompt always matches the selected color scheme.
# User@host is hardcoded per brand ("roo@xyz"); see TerminalScreen wiring.
# A stale ~/.bashrc (pre-branding, or stock Ubuntu) may re-inject root@localhost
# via PROMPT_COMMAND; override it so the brand survives, and guard PS1 itself.
export PS1="\[\e[32m\]roo@xyz\[\e[0m\]:\[\e[34m\]\w\[\e[0m\] \$ "
case "$PROMPT_COMMAND" in
  *roo@xyz*) ;;
  *) pc="${PROMPT_COMMAND%;}"; export PROMPT_COMMAND="${pc:+${pc}; }PS1='\[\e[32m\]roo@xyz\[\e[0m\]:\[\e[34m\]\w\[\e[0m\] \$ '" ;;
esac


# One-time base setup now runs inside setup.sh, which writes the marker files,
# so this is normally a no-op. It only blocks when an older install never
# finished (e.g. an app update that kept the sandbox) — after that first
# start the prompt appears instantly.
if [ ! -f "/.cache/.packages_ensured" ]; then
    if ensure_packages_once && ensure_nodejs_once; then
        clear
    fi
fi

command_not_found_handle() {
    printf "%s: comando nao encontrado\n" "$1" >&2
    return 127
}


alias ls='ls --color=auto'
alias grep='grep --color=auto'
alias egrep='egrep --color=auto'
alias fgrep='fgrep --color=auto'
alias pkg='apt'

# azterm: launcher embutido no APK (menu com terminal/opencode/build/backup).
# Extraido em $HOME/azterm pelo app - ver installAztermTool em TerminalFiles.kt.
# (tui.py fica em .alisu/: dela, BASE = $HOME/azterm = raiz da ferramenta)
alias azterm='python3 "$HOME/azterm/.alisu/tui.py"'

# Guard para rodar gradlew no terminal preparando ambiente (CMake/NDK/FUSE)
gradlew() {
    local _pdir="$PWD"
    if [ ! -f "$_pdir/gradlew" ] && [ -f "$_pdir/projeto/gradlew" ]; then
        _pdir="$_pdir/projeto"
    fi
    if [ ! -f "$_pdir/gradlew" ]; then
        echo "gradlew nao encontrado em $PWD" >&2
        return 1
    fi
    if [ -f "$HOME/azterm/.alisu/config_check.sh" ]; then
        (
            PROJETO_DIR="$_pdir"
            source "$HOME/azterm/.alisu/config_check.sh"
            config_check_and_run
        ) || true
    fi
    if [ -f "$HOME/azterm/.alisu/build-apk.sh" ] && ! ln -s "$_pdir/gradlew" "$_pdir/.l2s_probe.$$" 2>/dev/null; then
        rm -f "$_pdir/.l2s_probe.$$" 2>/dev/null || true
        case "${1:-}" in
            assembleDebug) bash "$HOME/azterm/.alisu/build-apk.sh" "$_pdir" debug; return $? ;;
            assembleRelease) bash "$HOME/azterm/.alisu/build-apk.sh" "$_pdir" release; return $? ;;
            bundleRelease) bash "$HOME/azterm/.alisu/build-apk.sh" "$_pdir" appbundle; return $? ;;
        esac
    else
        rm -f "$_pdir/.l2s_probe.$$" 2>/dev/null || true
    fi
    (cd "$_pdir" && bash ./gradlew "$@")
}

# Curses marker
if [ ! -f "$HOME/.cache/.azterm_curses_ensured" ]; then
    mkdir -p "$HOME/.cache" 2>/dev/null || true
    touch "$HOME/.cache/.azterm_curses_ensured" 2>/dev/null || true
fi

# Sincroniza as skills embarcadas para todos os agentes (atualiza automaticamente em novas versoes)
if [ -d "$HOME/azterm/.alisu/skills" ] && [ ! -f "$HOME/.cache/.azterm_skills_synced_v4" ]; then
    mkdir -p "$HOME/.opencode/skills" "$HOME/.config/opencode/skills" "$HOME/.claude/skills" "$HOME/.codex/skills" "$HOME/.gemini/skills" "$HOME/.cache" 2>/dev/null || true
    for _skdir in "$HOME/.opencode/skills" "$HOME/.config/opencode/skills" "$HOME/.claude/skills" "$HOME/.codex/skills" "$HOME/.gemini/skills"; do
        cp -rf "$HOME/azterm/.alisu/skills/"* "$_skdir/" 2>/dev/null || true
    done
    touch "$HOME/.cache/.azterm_skills_synced_v4" 2>/dev/null || true
fi

if [[ -f /initrc ]]; then
    # shellcheck disable=SC1090
    source /initrc
fi

# shellcheck disable=SC2164
if [ -n "$WKDIR" ] && [ "$WKDIR" != "/sdcard" ] && [ "$WKDIR" != "/sdcard/" ] && [ "$WKDIR" != "/storage/emulated/0" ] && [ "$WKDIR" != "/storage/emulated/0/" ]; then
    cd "$WKDIR" 2>/dev/null || cd "${WKDIR/#\/storage\/emulated\/0/\/sdcard}" 2>/dev/null || cd "${WKDIR/#\/sdcard/\/storage\/emulated\/0}" 2>/dev/null || cd "$HOME"
else
    cd "$HOME"
fi

if [ -n "$STARTUP_SCRIPT" ]; then
    _startup_run="$STARTUP_SCRIPT"
    unset STARTUP_SCRIPT
    eval "$_startup_run"
fi

# ── Armacy Zsh: instalado e ativado automaticamente em toda aba interativa ──
if [ -z "${BASH_EXECUTION_STRING:-}" ] && [ -z "${ARMACY_IN_ZSH:-}" ] && [ -z "${ARMACY_NO_ZSH:-}" ]; then
    if [ ! -f "$HOME/.armacy.zshrc" ] || ! grep -q "armacy-zsh-v3" "$HOME/.armacy.zshrc" 2>/dev/null; then
        cat > "$HOME/.armacy.zshrc" << 'ARMACY_ZSH_EOF'
# armacy-zsh-v3
setopt PROMPT_SUBST HIST_IGNORE_DUPS SHARE_HISTORY AUTO_CD COMPLETE_IN_WORD
HISTFILE="$HOME/.zsh_history"
HISTSIZE=5000
SAVEHIST=5000
autoload -Uz compinit && compinit -C 2>/dev/null
zstyle ':completion:*' matcher-list 'm:{a-z}={A-Za-z}'

armacy_git_branch() {
    local b
    b=$(git symbolic-ref --short HEAD 2>/dev/null || git rev-parse --short HEAD 2>/dev/null)
    [ -n "$b" ] && echo " %F{yellow}($b)%f"
}

if [[ -o interactive ]] && [ -z "${ARMACY_BANNER_SHOWN:-}" ]; then
    export ARMACY_BANNER_SHOWN=1
    print -P ""
    print -P "  %F{blue} ▀▄    %f"
    print -P "  %F{blue}  ▀█▄  %f  %B%F{cyan}armacy%f%b %F{magenta}zsh%f"
    print -P "  %F{blue} ▄█▀█▄ %f  %F{green}λ%f %F{white}linux arm64%f"
    print -P "  %F{blue}█▀   ▀█%f"
    print -P ""
fi

PROMPT='%F{blue}λ%f %F{cyan}%~%f$(armacy_git_branch) %F{magenta}❯%f '
alias ls='ls --color=auto'
alias ll='ls -lah'
alias la='ls -A'
alias azterm='python3 "$HOME/azterm/.alisu/tui.py"'
gradlew() {
    local _pdir="$PWD"
    if [ ! -f "$_pdir/gradlew" ] && [ -f "$_pdir/projeto/gradlew" ]; then
        _pdir="$_pdir/projeto"
    fi
    if [ ! -f "$_pdir/gradlew" ]; then
        echo "gradlew nao encontrado em $PWD" >&2
        return 1
    fi
    if [ -f "$HOME/azterm/.alisu/config_check.sh" ]; then
        bash -c 'PROJETO_DIR="$1"; source "$HOME/azterm/.alisu/config_check.sh"; config_check_and_run' _ "$_pdir" || true
    fi
    if [ -f "$HOME/azterm/.alisu/build-apk.sh" ] && ! ln -s "$_pdir/gradlew" "$_pdir/.l2s_probe.$$" 2>/dev/null; then
        rm -f "$_pdir/.l2s_probe.$$" 2>/dev/null || true
        case "${1:-}" in
            assembleDebug) bash "$HOME/azterm/.alisu/build-apk.sh" "$_pdir" debug; return $? ;;
            assembleRelease) bash "$HOME/azterm/.alisu/build-apk.sh" "$_pdir" release; return $? ;;
            bundleRelease) bash "$HOME/azterm/.alisu/build-apk.sh" "$_pdir" appbundle; return $? ;;
        esac
    else
        rm -f "$_pdir/.l2s_probe.$$" 2>/dev/null || true
    fi
    (cd "$_pdir" && bash ./gradlew "$@")
}
[ -f /initrc ] && source /initrc
ARMACY_ZSH_EOF
    fi
    if [ ! -f "$HOME/.zshrc" ] || ! grep -q "armacy.zshrc" "$HOME/.zshrc" 2>/dev/null; then
        echo '[ -f "$HOME/.armacy.zshrc" ] && source "$HOME/.armacy.zshrc"' >> "$HOME/.zshrc"
    fi
    if ! command -v zsh >/dev/null 2>&1 && command -v apt-get >/dev/null 2>&1; then
        echo "→ Instalando Armacy Zsh..."
        DEBIAN_FRONTEND=noninteractive dpkg --configure -a 2>/dev/null || true
        DEBIAN_FRONTEND=noninteractive apt-get update -qq 2>/dev/null && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq zsh 2>/dev/null || true
    fi
    if command -v zsh >/dev/null 2>&1; then
        export ARMACY_IN_ZSH=1
        export SHELL="$(command -v zsh)"
        exec zsh -i
    fi
fi
