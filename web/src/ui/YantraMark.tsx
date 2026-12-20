/**
 * The app's icon beside its name: the launcher icon (Cobalt, Day) on its blue tile, as
 * `public/yantra.svg` draws it for the tab. Inline so the header costs no second request, and on
 * the tile so it reads as the app's icon in a light theme and a dark one alike.
 */
export function YantraMark({ size = 20 }: { size?: number }) {
  return (
    <svg className="yantra-mark" width={size} height={size} viewBox="0 0 72 72" aria-hidden focusable="false">
      <rect width="72" height="72" rx="16" fill="#2456E6" />
      <path
        fill="none" stroke="#fff" strokeWidth="2.8" strokeLinejoin="round"
        d="M16.50 16.50L28.60 16.50Q30.15 16.50 30.15 14.95Q30.15 13.40 31.70 13.40L40.30 13.40Q41.85 13.40 41.85 14.95Q41.85 16.50 43.40 16.50L55.50 16.50L55.50 16.50L55.50 28.60Q55.50 30.15 57.05 30.15Q58.60 30.15 58.60 31.70L58.60 40.30Q58.60 41.850 57.05 41.85Q55.50 41.85 55.50 43.40L55.50 55.50L55.50 55.50L43.40 55.50Q41.85 55.50 41.85 57.05Q41.85 58.60 40.30 58.60L31.70 58.60Q30.15 58.60 30.15 57.05Q30.15 55.50 28.60 55.50L16.50 55.50L16.50 55.50L16.50 43.40Q16.50 41.85 14.95 41.85Q13.40 41.85 13.40 40.30L13.40 31.70Q13.40 30.15 14.95 30.15Q16.50 30.15 16.50 28.60L16.50 16.50Z"
      />
      <path fill="#fff" fillRule="evenodd" d="M36,22.5a13.5,13.5 0 1,0 0,27a13.5,13.5 0 1,0 0,-27ZM36,31.8a4.2,4.2 0 1,0 0,8.4a4.2,4.2 0 1,0 0,-8.4Z" />
    </svg>
  )
}
