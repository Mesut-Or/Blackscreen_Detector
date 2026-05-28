const streamForm = document.querySelector("#streamForm");
const emailForm = document.querySelector("#emailForm");
const stopButton = document.querySelector("#stopButton");
const statusDot = document.querySelector("#statusDot");
const statusText = document.querySelector("#statusText");

const fields = {
    running: document.querySelector("#running"),
    active: document.querySelector("#active"),
    retries: document.querySelector("#retries"),
    blackFrames: document.querySelector("#blackFrames"),
    frozenFrames: document.querySelector("#frozenFrames"),
    message: document.querySelector("#message")
};

async function request(path, options = {}) {
    const response = await fetch(path, {
        headers: {"Content-Type": "application/json"},
        ...options
    });
    const data = await response.json();
    if (!response.ok) {
        throw new Error(data.error || "Request failed");
    }
    return data;
}

function updateStatus(status) {
    statusDot.classList.toggle("active", status.active);
    statusText.textContent = status.running
        ? status.active ? "Stream active" : "Stream starting or inactive"
        : "Stopped";
    fields.running.textContent = status.running ? "Yes" : "No";
    fields.active.textContent = status.active ? "Yes" : "No";
    fields.retries.textContent = status.streamStartAttempt;
    fields.blackFrames.textContent = status.blackFrameCounter;
    fields.frozenFrames.textContent = status.frozenFrameCounter;
    fields.message.textContent = status.message || "-";
}

async function refreshStatus() {
    try {
        updateStatus(await request("/api/status"));
    } catch (error) {
        statusText.textContent = error.message;
        statusDot.classList.remove("active");
    }
}

streamForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    const button = streamForm.querySelector("button[type='submit']");
    button.disabled = true;
    try {
        const payload = {
            udpAddress: document.querySelector("#udpAddress").value,
            blackIntensity: Number(document.querySelector("#blackIntensity").value)
        };
        updateStatus(await request("/api/start", {
            method: "POST",
            body: JSON.stringify(payload)
        }));
    } finally {
        button.disabled = false;
    }
});

stopButton.addEventListener("click", async () => {
    stopButton.disabled = true;
    try {
        updateStatus(await request("/api/stop", {method: "POST"}));
    } finally {
        stopButton.disabled = false;
    }
});

emailForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    const button = emailForm.querySelector("button[type='submit']");
    button.disabled = true;
    try {
        const payload = Object.fromEntries(new FormData(emailForm).entries());
        await request("/api/email", {
            method: "POST",
            body: JSON.stringify(payload)
        });
        fields.message.textContent = "Email send requested";
    } finally {
        button.disabled = false;
    }
});

refreshStatus();
setInterval(refreshStatus, 3000);
