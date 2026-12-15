(function () {
    var DEFAULT_THEME = "#FF453A";
    var STORAGE_THEME = "uniqueSelectAdvancedReboot.theme";

    var SUPPORT_WALLETS = {
        btc: { label: "BTC Network (Native SegWit)", address: "bc1q7r5hnwsxkz9krrekkwvs0xalapumsjca27su4j" },
        bnb: { label: "BNB Smart Chain (BEP20)", address: "0x5a696aa4e9d9a83b25198151cf37a5c8c4621f34" },
        polygon: { label: "Polygon Network (POL / MATIC)", address: "0x5a696aa4e9d9a83b25198151cf37a5c8c4621f34" },
        ethereum: { label: "Ethereum Network (ERC20)", address: "0x5a696aa4e9d9a83b25198151cf37a5c8c4621f34" },
        usdc: { label: "USDC · Ethereum / Polygon / BNB", address: "0x5a696aa4e9d9a83b25198151cf37a5c8c4621f34" },
        usdt: { label: "USDT · Ethereum / Polygon / BNB", address: "0x5a696aa4e9d9a83b25198151cf37a5c8c4621f34" }
    };

    var ACTIONS = {
        reboot: {
            title: "Reboot Device",
            badge: "R",
            button: "Reboot Now",
            desc: "Restart your device normally and reload Android.",
            note: ""
        },
        shutdown: {
            title: "Shutdown Device",
            badge: "P",
            button: "Power Off",
            desc: "Power off the device completely until you turn it back on manually.",
            note: ""
        },
        recovery: {
            title: "Reboot to Recovery",
            badge: "RC",
            button: "Boot Recovery",
            desc: "Restart directly into your stock or custom recovery environment.",
            note: ""
        },
        bootloader: {
            title: "Reboot to Bootloader",
            badge: "BL",
            button: "Boot Bootloader",
            desc: "Restart into the hardware fastboot / bootloader screen.",
            note: ""
        },
        fastbootd: {
            title: "Reboot to Fastbootd",
            badge: "FB",
            button: "Boot Fastbootd",
            desc: "Restart into userspace fastbootd for dynamic partition flashing.",
            note: ""
        },
        soft_reboot: {
            title: "Soft Reboot",
            badge: "SR",
            button: "Soft Reboot",
            desc: "Quickly restart the Android framework without a full hardware power cycle.",
            note: ""
        },
        safe_mode: {
            title: "Reboot to Safe Mode",
            badge: "SM",
            button: "Boot Safe Mode",
            desc: "Restart Android with all third-party apps temporarily disabled.",
            note: "Reboot normally afterward to exit Safe Mode."
        },
        userspace: {
            title: "Userspace Reboot",
            badge: "UR",
            button: "Userspace Reboot",
            desc: "Fast Android 11+ restart that skips the bootloader and kernel stage.",
            note: ""
        },
        download: {
            title: "Reboot to Download Mode",
            badge: "DL",
            button: "Download Mode",
            desc: "Restart into firmware download mode (supported on Samsung / MediaTek devices).",
            note: ""
        },
        edl: {
            title: "Reboot to EDL Mode",
            badge: "EDL",
            button: "Boot EDL",
            desc: "Restart into Qualcomm Emergency Download (9008) mode.",
            note: "Warning: The screen stays black in EDL mode until flashed or force-restarted by holding Power."
        },
        restart_systemui: {
            title: "Restart SystemUI",
            badge: "UI",
            button: "Restart UI",
            desc: "Reload the status bar, navigation bar, and quick settings panel without rebooting.",
            note: ""
        },
        screen_off: {
            title: "Lock & Turn Screen Off",
            badge: "LK",
            button: "Lock Screen",
            desc: "Immediately turn off the display and lock the device.",
            note: ""
        }
    };

    var state = {
        probing: true,
        rootAvailable: false,
        rootManager: "Checking…",
        rootVersion: "",
        deviceName: "Android Device",
        androidVersion: "?",
        apiLevel: 0,
        uptime: "1m",
        slotLabel: "Standard",
        selinux: "Unknown",
        userspaceSupported: false,
        settings: {
            confirmBeforeAction: true,
            syncBeforeReboot: true
        },
        pendingActionId: null
    };

    var toastTimer = 0;

    function $(id) {
        return document.getElementById(id);
    }

    function validHex(value) {
        var hex = (value || "").replace(/\s/g, "");
        if (hex && hex.charAt(0) !== "#") hex = "#" + hex;
        return /^#[0-9a-fA-F]{6}$/.test(hex) ? hex.toUpperCase() : null;
    }

    function applyTheme(value, save) {
        var hex = validHex(value);
        if (!hex) return false;
        var r = parseInt(hex.substr(1, 2), 16);
        var g = parseInt(hex.substr(3, 2), 16);
        var b = parseInt(hex.substr(5, 2), 16);
        var lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
        var onColor = lum > 0.56 ? "#0B0E14" : "#FFFFFF";
        var softBg = "rgba(" + r + "," + g + "," + b + ",0.15)";
        var softBorder = "rgba(" + r + "," + g + "," + b + ",0.40)";

        var style = $("dynamicTheme");
        if (!style) {
            style = document.createElement("style");
            style.id = "dynamicTheme";
            document.getElementsByTagName("head")[0].appendChild(style);
        }
        style.textContent =
            ".accent-text,.brand-icon,.bottom-opt-btn svg,.crypto-coin-badge,.about-ver{color:" + hex + "!important;}" +
            ".accent-fill,.btn-primary-balanced,.btn-modal-save{background-color:" + hex + "!important;border-color:" + hex + "!important;color:" + onColor + "!important;}" +
            ".state-pill:not(.state-warn),.chip-accent,.accent-soft,.btn-copy-crypto,.about-icon-badge{background-color:" + softBg + "!important;border-color:" + softBorder + "!important;color:" + hex + "!important;}" +
            ".action-tile.tile-primary{border-color:" + softBorder + "!important;}" +
            ".switch-mini input:checked + .slider-mini{background-color:" + hex + "!important;}" +
            ".theme-hex:focus{border-color:" + hex + "!important;}";

        if ($("themePreview")) $("themePreview").style.backgroundColor = hex;
        if ($("themeHex")) $("themeHex").value = hex;

        if (save) {
            try { localStorage.setItem(STORAGE_THEME, hex); } catch (ignored) {}
            if (window.AndroidReboot && AndroidReboot.saveThemeColor) {
                AndroidReboot.saveThemeColor(hex);
            }
        }
        return true;
    }

    function showToast(msg) {
        var toast = $("toast");
        if (!toast) return;
        toast.textContent = msg;
        toast.className = "toast show";
        window.clearTimeout(toastTimer);
        toastTimer = window.setTimeout(function () {
            toast.className = "toast";
        }, 2400);
    }

    function openModal(id) {
        var el = $(id);
        if (!el) return;
        el.style.display = "flex";
        if (window.AndroidReboot && AndroidReboot.setModalOpen) {
            AndroidReboot.setModalOpen(true);
        }
    }

    function closeModal(id) {
        var el = $(id);
        if (el) el.style.display = "none";
        syncModalFlag();
    }

    function closeTopModal() {
        var modals = document.querySelectorAll(".modal-overlay");
        for (var i = modals.length - 1; i >= 0; i--) {
            if (modals[i].style.display !== "none") {
                modals[i].style.display = "none";
                break;
            }
        }
        syncModalFlag();
    }

    function syncModalFlag() {
        var anyOpen = false;
        var modals = document.querySelectorAll(".modal-overlay");
        for (var i = 0; i < modals.length; i++) {
            if (modals[i].style.display !== "none") {
                anyOpen = true;
                break;
            }
        }
        if (window.AndroidReboot && AndroidReboot.setModalOpen) {
            AndroidReboot.setModalOpen(anyOpen);
        }
    }

    function switchTab(tabId) {
        var tabs = document.querySelectorAll(".tab-panel");
        for (var i = 0; i < tabs.length; i++) {
            tabs[i].className = tabs[i].id === tabId ? "tab-panel active" : "tab-panel";
        }
        var btns = document.querySelectorAll(".tab-btn");
        for (var j = 0; j < btns.length; j++) {
            var target = btns[j].getAttribute("data-tab");
            btns[j].className = target === tabId ? "tab-btn active" : "tab-btn";
        }
    }

    function renderUI() {
        var pill = $("heroStatePill");
        var title = $("heroDeviceTitle");
        var rootChip = $("chipRootMgr");

        if (state.probing) {
            pill.textContent = "CHECKING";
            pill.className = "state-pill";
            rootChip.textContent = "Checking Root";
        } else if (state.rootAvailable) {
            pill.textContent = "ROOT READY";
            pill.className = "state-pill";
            rootChip.textContent = state.rootManager;
        } else {
            pill.textContent = "NO ROOT";
            pill.className = "state-pill state-warn";
            rootChip.textContent = "Root Needed";
        }

        title.textContent = state.deviceName || "Android Device";
        $("chipAndroidVer").textContent = "Android " + (state.androidVersion || "?");
        $("chipSlot").textContent = state.slotLabel || "Standard";
        $("chipConfirmState").textContent = state.settings.confirmBeforeAction ? "Confirm ON" : "Instant Tap";

        $("infoDevice").textContent = state.deviceName || "Android Device";
        $("infoAndroid").textContent = "Android " + (state.androidVersion || "?") + (state.apiLevel ? " (API " + state.apiLevel + ")" : "");
        if (state.probing) {
            $("infoRoot").textContent = "Checking…";
        } else if (state.rootAvailable) {
            $("infoRoot").textContent = state.rootManager + (state.rootVersion ? " · " + state.rootVersion : "");
        } else {
            $("infoRoot").textContent = "Not Granted";
        }
        $("infoSlotUptime").textContent = (state.slotLabel || "Standard") + " · Up " + (state.uptime || "1m");

        $("toggleConfirm").checked = !!state.settings.confirmBeforeAction;
        $("toggleSync").checked = !!state.settings.syncBeforeReboot;

        var userspaceTile = $("tileUserspace");
        var userspaceDesc = $("descUserspace");
        if (userspaceTile && userspaceDesc) {
            if (state.apiLevel && state.apiLevel < 30) {
                userspaceTile.className = "action-tile tile-muted";
                userspaceDesc.textContent = "Needs Android 11+";
            } else {
                userspaceTile.className = "action-tile";
                userspaceDesc.textContent = "Fast kernel-skip reboot";
            }
        }
    }

    function saveCurrentSettings() {
        if (window.AndroidReboot && AndroidReboot.saveSettings) {
            AndroidReboot.saveSettings(JSON.stringify(state.settings));
        }
        renderUI();
    }

    function requestPowerAction(actionId) {
        var meta = ACTIONS[actionId];
        if (!meta) return;

        if (actionId === "userspace" && state.apiLevel && state.apiLevel < 30) {
            showToast("Userspace reboot needs Android 11+. Use Soft Reboot instead.");
            return;
        }

        if (!state.probing && !state.rootAvailable) {
            showToast("Root access required. Grant root in Magisk, KernelSU, or APatch.");
            return;
        }

        if (state.settings.confirmBeforeAction) {
            state.pendingActionId = actionId;
            $("confirmBadge").textContent = meta.badge;
            $("confirmTitle").textContent = meta.title + "?";
            $("confirmMessage").textContent = meta.desc;
            $("btnConfirmGo").textContent = meta.button;
            if (meta.note) {
                $("confirmNote").textContent = meta.note;
                $("confirmNote").style.display = "block";
            } else {
                $("confirmNote").style.display = "none";
            }
            openModal("confirmModal");
        } else {
            executePowerAction(actionId);
        }
    }

    function executePowerAction(actionId) {
        if (!window.AndroidReboot || !AndroidReboot.runPowerAction) {
            showToast("Root bridge unavailable.");
            return;
        }
        showToast("Running " + ACTIONS[actionId].title + "…");
        AndroidReboot.runPowerAction(actionId, !!state.settings.syncBeforeReboot);
    }

    function updateCryptoDisplay() {
        var coin = $("selectCryptoCoin").value;
        var entry = SUPPORT_WALLETS[coin] || SUPPORT_WALLETS.btc;
        $("cryptoBadge").textContent = entry.label;
        $("cryptoAddressDisplay").textContent = entry.address;
    }

    function bindEvents() {
        var tabBtns = document.querySelectorAll(".tab-btn");
        for (var i = 0; i < tabBtns.length; i++) {
            (function (btn) {
                btn.addEventListener("click", function () {
                    switchTab(btn.getAttribute("data-tab"));
                });
            })(tabBtns[i]);
        }

        var actionTiles = document.querySelectorAll(".action-tile");
        for (var j = 0; j < actionTiles.length; j++) {
            (function (tile) {
                tile.addEventListener("click", function () {
                    requestPowerAction(tile.getAttribute("data-action"));
                });
            })(actionTiles[j]);
        }

        $("toggleConfirm").addEventListener("change", function () {
            state.settings.confirmBeforeAction = !!$("toggleConfirm").checked;
            saveCurrentSettings();
            showToast(state.settings.confirmBeforeAction ? "Confirmation enabled." : "Instant tap mode enabled.");
        });

        $("toggleSync").addEventListener("change", function () {
            state.settings.syncBeforeReboot = !!$("toggleSync").checked;
            saveCurrentSettings();
            showToast(state.settings.syncBeforeReboot ? "Storage sync enabled." : "Storage sync disabled.");
        });

        $("btnRecheckRoot").addEventListener("click", function () {
            state.probing = true;
            renderUI();
            if (window.AndroidReboot && AndroidReboot.probeDevice) {
                AndroidReboot.probeDevice();
            }
            showToast("Checking root access…");
        });

        $("btnConfirmGo").addEventListener("click", function () {
            var id = state.pendingActionId;
            state.pendingActionId = null;
            closeModal("confirmModal");
            if (id) executePowerAction(id);
        });

        $("btnTheme").addEventListener("click", function () {
            $("themeError").textContent = "";
            openModal("themeModal");
        });

        $("themeHex").addEventListener("input", function () {
            var hex = validHex($("themeHex").value);
            if (hex) {
                $("themePreview").style.backgroundColor = hex;
                $("themeError").textContent = "";
            }
        });

        $("btnThemeApply").addEventListener("click", function () {
            if (!applyTheme($("themeHex").value, true)) {
                $("themeError").textContent = "Enter a valid 6-digit HEX code, like #FF453A.";
                return;
            }
            $("themeError").textContent = "";
            closeModal("themeModal");
            showToast("Theme color updated.");
        });

        $("btnThemeReset").addEventListener("click", function () {
            applyTheme(DEFAULT_THEME, true);
            $("themeError").textContent = "";
            showToast("Default theme restored.");
        });

        $("btnRefresh").addEventListener("click", function () {
            state.probing = true;
            renderUI();
            if (window.AndroidReboot && AndroidReboot.probeDevice) {
                AndroidReboot.probeDevice();
            }
            showToast("Refreshing device status…");
        });

        $("btnAbout").addEventListener("click", function () {
            updateCryptoDisplay();
            openModal("aboutModal");
        });

        $("selectCryptoCoin").addEventListener("change", updateCryptoDisplay);

        $("btnCopyCryptoAddress").addEventListener("click", function () {
            var addr = $("cryptoAddressDisplay").textContent;
            if (window.AndroidReboot && AndroidReboot.copyText) {
                AndroidReboot.copyText(addr);
            }
            showToast("Support address copied.");
        });

        $("btnVisitRepo").addEventListener("click", function () {
            if (window.AndroidReboot && AndroidReboot.openRepository) {
                AndroidReboot.openRepository();
            }
        });

        var closeBtns = document.querySelectorAll("[data-close]");
        for (var c = 0; c < closeBtns.length; c++) {
            (function (btn) {
                btn.addEventListener("click", function () {
                    closeModal(btn.getAttribute("data-close"));
                });
            })(closeBtns[c]);
        }

        var overlays = document.querySelectorAll(".modal-overlay");
        for (var o = 0; o < overlays.length; o++) {
            (function (overlay) {
                overlay.addEventListener("click", function (ev) {
                    if (ev.target === overlay) {
                        closeModal(overlay.id);
                    }
                });
            })(overlays[o]);
        }
    }

    window.nativeReady = function (themeHex, initialData) {
        applyTheme(themeHex || DEFAULT_THEME, false);
        if (initialData) {
            if (initialData.settings) state.settings = initialData.settings;
            if (initialData.deviceName) state.deviceName = initialData.deviceName;
            if (initialData.androidVersion) state.androidVersion = initialData.androidVersion;
            if (initialData.apiLevel) state.apiLevel = initialData.apiLevel;
            if (initialData.uptime) state.uptime = initialData.uptime;
            if (typeof initialData.userspaceSupported === "boolean") {
                state.userspaceSupported = initialData.userspaceSupported;
            }
        }
        renderUI();
    };

    window.onProbeResult = function (probe) {
        state.probing = false;
        if (probe) {
            state.rootAvailable = !!probe.rootAvailable;
            state.rootManager = probe.rootManager || (state.rootAvailable ? "Root Shell" : "No Root Access");
            state.rootVersion = probe.rootVersion || "";
            if (probe.deviceName) state.deviceName = probe.deviceName;
            if (probe.androidVersion) state.androidVersion = probe.androidVersion;
            if (probe.apiLevel) state.apiLevel = probe.apiLevel;
            if (probe.uptime) state.uptime = probe.uptime;
            if (probe.slotLabel) state.slotLabel = probe.slotLabel;
            if (probe.selinux) state.selinux = probe.selinux;
            if (typeof probe.userspaceSupported === "boolean") {
                state.userspaceSupported = probe.userspaceSupported;
            }
        }
        renderUI();
    };

    window.onActionResult = function (res) {
        if (!res) return;
        if (typeof res.rootAvailable === "boolean" && !res.rootAvailable) {
            state.rootAvailable = false;
            state.rootManager = "No Root Access";
            renderUI();
        }
        if (res.message) {
            showToast(res.message);
        }
    };

    window.closeTopModal = closeTopModal;

    function init() {
        var savedTheme = DEFAULT_THEME;
        try {
            savedTheme = localStorage.getItem(STORAGE_THEME) || DEFAULT_THEME;
        } catch (ignored) {}
        applyTheme(savedTheme, false);
        bindEvents();
        updateCryptoDisplay();
        renderUI();
    }

    init();
})();
