// Deterministic layered mountain silhouettes and moonlight on the lake.
import { memo } from "react";
export default memo(function Sky() {
  let seed = 19;
  const rnd = () => (seed = (seed * 16807) % 2147483647) / 2147483647;
  return (
    <svg
      className="sky"
      aria-hidden
      viewBox="671 0 410 410"
      preserveAspectRatio="xMidYMid slice"
    >
      <defs>
        <linearGradient id="night" x2="0" y2="1">
          {["#3e5286", "#8985bf", "#f7b6b6", "#777fb0", "#283763"].map(
            (c, i) => (
              <stop key={c} offset={[0, 0.39, 0.65, 0.7, 1][i]} stopColor={c} />
            ),
          )}
        </linearGradient>
        <radialGradient id="halo">
          <stop stopColor="#ffe1bf" stopOpacity=".55" />
          <stop offset="1" stopColor="#ffc7ca" stopOpacity="0" />
        </radialGradient>
        <filter id="grain">
          <feTurbulence
            baseFrequency=".66"
            numOctaves="3"
            stitchTiles="stitch"
          />
        </filter>
      </defs>
      <rect width="1200" height="410" fill="url(#night)" />
      <circle cx="876" cy="145" r="185" fill="url(#halo)" />
      {Array.from({ length: 154 }, (_, i) => (
        <circle
          key={i}
          cx={rnd() * 1200}
          cy={rnd() * 180}
          r={rnd() * 1.25}
          fill="white"
          opacity={rnd()}
        />
      ))}
      <circle cx="876" cy="145" r="48" fill="#fff1df" />
      {Array.from({ length: 24 }, (_, i) => (
        <ellipse
          key={i}
          cx={rnd() * 1200}
          cy={150 + rnd() * 100}
          rx={30 + rnd() * 130}
          ry={rnd() * 3}
          fill="#ffdecd"
          opacity=".15"
        />
      ))}
      {["#8d7ea5", "#676797", "#444f80", "#293963", "#192949"].map(
        (fill, j) => {
          let d = "M0 280",
            noise = 0;
          for (let x = 0; x <= 1200; x += 2) {
            noise = noise * 0.91 + rnd() * 4 - 2;
            const y =
              238 +
              j * 16 -
              Math.abs(x - 882) * (0.17 + j * 0.026) +
              noise +
              17 * Math.sin(x / 56 + j * 4) +
              7 * Math.sin(x / 23 + j);
            d += " L" + x + " " + Math.min(280, y);
          }
          return <path key={j} d={d + " L1200 280Z"} fill={fill} />;
        },
      )}
      {Array.from({ length: 410 }, (_, i) => {
        let t = rnd(),
          x = i % 2 ? rnd() * 1200 : 876 + (rnd() - 0.5) * (45 + t * 200);
        return (
          <rect
            key={i}
            x={x}
            y={280 + t * 130}
            width={2 + rnd() * 46}
            height={0.3 + rnd() * 1.6}
            fill={i % 2 ? "#283355" : "#ffe1cd"}
            opacity={rnd() * (1 - t) * 0.85}
          />
        );
      })}
      <path
        fill="#172343"
        d="M0 260L530 260 650 290 740 300 805 326 684 337 786 373 828 410H0ZM1200 243L1120 280 1040 300 1010 313 1140 330 964 390 940 410H1200Z"
      />
      {Array.from({ length: 205 }, (_, i) => {
        let x = i % 2 ? 480 + rnd() * 290 : 1030 + rnd() * 180;
        let y = x < 900 ? 310 + (x - 720) * 0.22 : 310 - (x - 1040) * 0.31;
        return (
          <path
            key={i}
            fill="#172343"
            transform={
              "translate(" +
              x +
              " " +
              (y + 12) +
              ") scale(" +
              (rnd() * 0.9 + 0.21) +
              ")"
            }
            d="M0 -85L-6 -53 -3 -55 -10 -33 -6 -35 -14 0H14L6 -35 10 -33 3 -55 6 -53Z"
          />
        );
      })}
      <rect width="100%" height="100%" filter="url(#grain)" opacity=".085" />
    </svg>
  );
});
