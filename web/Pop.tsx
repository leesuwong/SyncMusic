import {
  useState,
  useRef,
  useLayoutEffect,
  type ReactNode,
  type ButtonHTMLAttributes,
} from "react";
export function Button({
  busy,
  children,
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { busy?: boolean }) {
  return (
    <button {...props} disabled={busy || props.disabled} aria-busy={busy}>
      <span>{children}</span>
    </button>
  );
}
export function Pop({
  label,
  trigger,
  children,
}: {
  label: string;
  trigger: ReactNode;
  children: ReactNode;
}) {
  const [open, set] = useState(false),
    root = useRef<HTMLDivElement>(null),
    panel = useRef<HTMLDivElement>(null);
  function close() {
    set(false);
    root.current?.querySelector("button")?.focus({ preventScroll: true });
  }
  useLayoutEffect(() => {
    if (!open) return;
    const el = panel.current!,
      btn = root.current!.firstElementChild!;
    function place() {
      const b = btn.getBoundingClientRect();
      el.style.left =
        Math.max(
          10,
          Math.min(innerWidth - el.offsetWidth - 10, b.right - el.offsetWidth),
        ) + "px";
      el.style.top =
        Math.max(
          8,
          b.bottom + el.offsetHeight + 16 > innerHeight
            ? b.top - el.offsetHeight - 8
            : b.bottom + 8,
        ) + "px";
    }
    place();
    el.querySelector("button")?.focus({ preventScroll: true });
    function outside(e: MouseEvent) {
      if (!root.current?.contains(e.target as Node)) set(false);
    }
    function key(e: KeyboardEvent) {
      if (e.key === "Escape") {
        e.preventDefault();
        close();
        return;
      }
      if (!el.contains(e.target as Node)) return;
      const items = Array.from(
        el.querySelectorAll<HTMLElement>("button:enabled,a[href]"),
      );
      if (!items.length) return;
      const index = items.indexOf(document.activeElement as HTMLElement);
      let next: number;
      switch (e.key) {
        case "Home":
          next = 0;
          break;
        case "End":
          next = items.length - 1;
          break;
        case "ArrowDown":
          next = (index + 1) % items.length;
          break;
        case "ArrowUp":
          next = (index + items.length - 1) % items.length;
          break;
        default:
          return;
      }
      e.preventDefault();
      items[next].focus();
    }
    document.addEventListener("click", outside, true);
    document.addEventListener("keydown", key);
    window.addEventListener("resize", place);
    window.addEventListener("scroll", place, true);
    return () => {
      document.removeEventListener("click", outside, true);
      document.removeEventListener("keydown", key);
      window.removeEventListener("resize", place);
      window.removeEventListener("scroll", place, true);
    };
  }, [open]);
  return (
    <div
      className="pop"
      ref={root}
      onBlur={(e) => {
        if (e.relatedTarget && !e.currentTarget.contains(e.relatedTarget))
          set(false);
      }}
    >
      <Button
        aria-label={label}
        aria-expanded={open}
        onClick={() => set(!open)}
      >
        {trigger}
      </Button>
      {open && (
        <div
          role="group"
          aria-label={label}
          className="panel glass"
          ref={panel}
          onClick={close}
        >
          {children}
        </div>
      )}
    </div>
  );
}
