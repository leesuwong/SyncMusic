let checking = false;
async function retry(){
  if (checking) return;
  checking = true;
  try {
    const response = await fetch("/api/status", { cache:"no-store" });
    if (!response.ok) throw Error();
    if (location.pathname === "/offline.html") location.replace("/");
    else location.reload();
  } catch {
    document.querySelector("button").textContent = "연결 대기 중 · 다시 시도";
  } finally { checking = false; }
}
document.querySelector("button").addEventListener("click", retry);
window.addEventListener("online", retry);
document.addEventListener("visibilitychange", () => { if (!document.hidden) retry(); });
setInterval(() => { if (!document.hidden && navigator.onLine) retry(); }, 4000);
