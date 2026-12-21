try {
  const color=localStorage.getItem("sm-signature-mode")==="dark"?"#10121a":"#f7f7f9";
  document.documentElement.style.backgroundColor=color;
  document.querySelector('meta[name="theme-color"]').content=color;
} catch { /* storage disabled */ }