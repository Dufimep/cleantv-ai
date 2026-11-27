(function () {
    "use strict";

    var state = {
        messages: [],
        device: null,
        network: null
    };

    function $(id) {
        return document.getElementById(id);
    }

    function setClock() {
        var now = new Date();
        var hh = String(now.getHours()).padStart(2, "0");
        var mm = String(now.getMinutes()).padStart(2, "0");
        $("clock").textContent = hh + ":" + mm;
    }

    setInterval(setClock, 10000);
    setClock();

    // ---- tab navigation ----
    var tabs = document.querySelectorAll(".tab");
    Array.prototype.forEach.call(tabs, function (tab) {
        tab.addEventListener("click", function () {
            Array.prototype.forEach.call(tabs, function (t) { t.classList.remove("active"); });
            tab.classList.add("active");
            document.querySelectorAll(".page").forEach(function (p) { p.classList.remove("active"); });
            $(tab.dataset.tab).classList.add("active");
        });
    });

    // ---- device info ----
    function loadDevice() {
        var model = "Samsung TV";
        var firmware = "-";
        try {
            if (typeof webapis !== "undefined" && webapis.productinfo) {
                model = webapis.productinfo.getModel() || model;
                firmware = webapis.productinfo.getFirmware() || firmware;
            }
        } catch (e) { /* emulator */ }
        state.device = { model: model, firmware: firmware };
        $("device").textContent = model + "\nFirmware " + firmware;
    }

    function loadNetwork() {
        var type = "-";
        var ip = "-";
        try {
            if (typeof webapis !== "undefined" && webapis.network) {
                var t = webapis.network.getActiveConnectionType();
                type = t === 0 ? "Disconnected" : t === 1 ? "WiFi" : t === 2 ? "Ethernet" : String(t);
                try { ip = webapis.network.getIp() || "-"; } catch (e) { /* older Tizen */ }
            }
        } catch (e) { /* emulator */ }
        state.network = { type: type, ip: ip };
        $("network").textContent = type + "\nIP " + ip;
    }

    loadDevice();
    loadNetwork();

    // ---- local canned agent ----
    function localReply(text) {
        var t = text.toLowerCase();
        if (t.indexOf("dns") >= 0 || t.indexOf("iklan") >= 0 || t.indexOf("adblock") >= 0) {
            return "Untuk Samsung: Settings → Connection → Network → Network Status → IP Settings → DNS Setting → Enter manually → 94.140.14.14. Iklan di YouTube tetap tidak bisa dihapus.";
        }
        if (t.indexOf("bersih") >= 0 || t.indexOf("cache") >= 0) {
            return "Buka Settings → Support → Device Care → Start. Hapus app yang tidak dipakai dengan menahan tombol OK di Home. Tizen tidak mengizinkan app pihak ketiga menghapus cache app lain.";
        }
        if (t.indexOf("status") >= 0 || t.indexOf("perangkat") >= 0) {
            return "Model: " + (state.device ? state.device.model : "-") +
                "\nFirmware: " + (state.device ? state.device.firmware : "-") +
                "\nJaringan: " + (state.network ? state.network.type + " · " + state.network.ip : "-");
        }
        if (t.indexOf("halo") >= 0 || t.indexOf("hai") >= 0) {
            return "Halo! Saya CleanTV AI versi Tizen. Coba tanya “cara blokir iklan”, “cara bersihkan tv”, atau “status perangkat”.";
        }
        return "Saya bisa bantu soal: blokir iklan (DNS), membersihkan TV Samsung, dan info perangkat. Isi API key di Pengaturan untuk jawaban AI yang lebih bebas.";
    }

    // ---- chat ----
    function addBubble(text, isUser) {
        var div = document.createElement("div");
        div.className = "bubble " + (isUser ? "user" : "ai");
        div.textContent = text;
        $("chat").appendChild(div);
        $("chat").scrollTop = $("chat").scrollHeight;
        return div;
    }

    function loadConfig() {
        $("apiKey").value = localStorage.getItem("cleantv_key") || "";
        $("baseUrl").value = localStorage.getItem("cleantv_base") || "https://api.openai.com/v1";
        $("model").value = localStorage.getItem("cleantv_model") || "gpt-4o-mini";
    }

    loadConfig();

    $("saveCfg").addEventListener("click", function () {
        localStorage.setItem("cleantv_key", $("apiKey").value.trim());
        localStorage.setItem("cleantv_base", $("baseUrl").value.trim() || "https://api.openai.com/v1");
        localStorage.setItem("cleantv_model", $("model").value.trim() || "gpt-4o-mini");
        addBubble("Pengaturan disimpan.", false);
    });

    function cloudReply(text) {
        var key = localStorage.getItem("cleantv_key");
        var base = (localStorage.getItem("cleantv_base") || "https://api.openai.com/v1").replace(/\/$/, "");
        var model = localStorage.getItem("cleantv_model") || "gpt-4o-mini";
        if (!key) return Promise.resolve(localReply(text));

        var history = state.messages.slice(-10).map(function (m) {
            return { role: m.role, content: m.content };
        });
        history.unshift({
            role: "system",
            content: "Kamu CleanTV AI di Samsung Tizen TV. Jawab singkat bahasa Indonesia. " +
                "Kamu tidak bisa mengubah sistem TV; beri langkah manual di menu Samsung."
        });
        history.push({ role: "user", content: text });

        return fetch(base + "/chat/completions", {
            method: "POST",
            headers: {
                "Content-Type": "application/json",
                "Authorization": "Bearer " + key
            },
            body: JSON.stringify({ model: model, messages: history, temperature: 0.4 })
        }).then(function (r) {
            if (!r.ok) throw new Error("HTTP " + r.status);
            return r.json();
        }).then(function (data) {
            var msg = data.choices && data.choices[0] && data.choices[0].message;
            return (msg && msg.content) || localReply(text);
        }).catch(function (e) {
            return "AI cloud gagal (" + e.message + "). " + localReply(text);
        });
    }

    function send() {
        var text = $("prompt").value.trim();
        if (!text) return;
        $("prompt").value = "";
        addBubble(text, true);
        state.messages.push({ role: "user", content: text });
        var pending = addBubble("…", false);
        cloudReply(text).then(function (reply) {
            pending.textContent = reply;
            state.messages.push({ role: "assistant", content: reply });
        });
    }

    $("send").addEventListener("click", send);
    $("prompt").addEventListener("keydown", function (e) {
        if (e.key === "Enter") send();
    });

    // ---- home actions ----
    $("btnDns").addEventListener("click", function () {
        $("homeMsg").textContent =
            "Cara blokir iklan di Samsung:\n" +
            "1. Home → Settings → All Settings → Connection → Network → Network Status.\n" +
            "2. IP Settings → DNS Setting → Enter manually.\n" +
            "3. Isi 94.140.14.14 (AdGuard) → OK.\n" +
            "4. Kalau ada Private DNS, isi dns.adguard-dns.com.\n\n" +
            "Catatan: iklan di dalam YouTube tidak bisa dihapus lewat DNS.";
    });

    $("btnClean").addEventListener("click", function () {
        $("homeMsg").textContent =
            "Membersihkan TV Samsung:\n" +
            "1. Settings → Support → Device Care → Start.\n" +
            "2. Hapus app yang tidak dipakai (tahan OK di Home → Remove).\n" +
            "3. Matikan Usage & Diagnostics dan Advertising ID.\n\n" +
            "Tizen tidak mengizinkan app pihak ketiga menghapus cache app lain.";
    });

    $("btnAsk").addEventListener("click", function () {
        document.querySelector('.tab[data-tab="ai"]').click();
        $("prompt").focus();
    });

    // fokus awal untuk remote
    $("btnDns").focus();
})();
