import { useEffect, useRef, useState } from 'react'

const paths = {
  chat: <path d="M20.5 11.5a8.5 8.5 0 0 1-8.5 8.5H4l1.6-4A8.5 8.5 0 1 1 20.5 11.5Z"/>,
  feed: <><rect x="4" y="4" width="16" height="16" rx="3"/><path d="M8 9h8m-8 4h8m-8 3h4"/></>,
  people: <><path d="M16 21v-2a4 4 0 0 0-4-4H7a4 4 0 0 0-4 4v2m19 0v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75"/><circle cx="9.5" cy="7" r="4"/></>,
  bookmark: <path d="M6 5a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v15l-6-4-6 4z"/>,
  play: <><rect x="3" y="4" width="18" height="16" rx="4"/><path d="m10 8 5 4-5 4z"/></>,
  bell: <path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9m-8 12a2 2 0 0 0 4 0"/>,
  settings: <><circle cx="12" cy="12" r="3"/><path d="M10 3h4l.6 2.4 2 .9L19 5l2 3.5-1.8 1.8v2.5l1.8 1.7-2 3.5-2.4-.7-2 .9L14 21h-4l-.6-2.3-2-.9-2.4.9-2-3.5 1.8-1.8v-2.5L3 9l2-3.5 2.4.8 2-.9z"/></>,
  search: <><circle cx="10.8" cy="10.8" r="6.3"/><path d="m16 16 4 4"/></>,
  compose: <><path d="M13 4H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-7m-10 4 .7-3.2 7.8-7.8a1.4 1.4 0 0 1 2 2l-7.8 7.8z"/></>,
  phone: <path d="m7 3 3 5-2.4 2.4a13 13 0 0 0 6 6L16 14l5 3c0 2.3-1.4 4-3.5 4C10.2 21 3 13.8 3 6.5 3 4.4 4.7 3 7 3Z"/>,
  video: <><rect x="3" y="6" width="12" height="12" rx="3"/><path d="m15 10 6-3v10l-6-3"/></>,
  info: <><circle cx="12" cy="12" r="9"/><path d="M12 11v5m0-8h.01"/></>,
  more: <><circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/></>,
  plus: <path d="M12 5v14m-7-7h14"/>,
  smile: <><circle cx="12" cy="12" r="9"/><path d="M8 14a4.5 4.5 0 0 0 8 0m-7-5h.01m6 0h.01"/></>,
  clip: <path d="m9 13 5.6-5.6a2 2 0 0 1 2.8 2.8l-7.8 7.9a3.5 3.5 0 0 1-5-5l8-8a5 5 0 0 1 7 7l-7.3 7.3"/>,
  send: <><path d="m21 3-7 18-3.6-7.4L3 10zM21 3 10.4 13.6"/></>,
  checks: <path d="m2 12 4 4 8-8m-4 7 1 1 9-9"/>,
  check: <path d="m5 12 4 4L19 6"/>,
  close: <path d="m6 6 12 12M18 6 6 18"/>,
  back: <path d="m14 6-6 6 6 6"/>,
  down: <path d="m6 9 6 6 6-6"/>,
  arrow: <path d="M5 12h14m-6-6 6 6-6 6"/>,
  heart: <path d="M20.8 8.6c0 4.8-8.8 9.7-8.8 9.7S3.2 13.4 3.2 8.6a4.5 4.5 0 0 1 8.8-1.2 4.5 4.5 0 0 1 8.8 1.2Z"/>,
  share: <path d="m14 5 7 7-7 7v-4c-4 0-7 1-11 4 1-6 5-10 11-10z"/>,
  moon: <path d="M20 15a8.5 8.5 0 0 1-11-11 8.5 8.5 0 1 0 11 11Z"/>,
  sun: <><circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5m11 11L19 19m0-14-1.5 1.5m-11 11L5 19"/></>,
  lock: <><rect x="5" y="10" width="14" height="11" rx="2"/><path d="M8 10V7a4 4 0 1 1 8 0v3m-4 5v2"/></>,
  globe: <><circle cx="12" cy="12" r="9"/><ellipse cx="12" cy="12" rx="4" ry="9"/><path d="M3 12h18"/></>,
  mic: <><rect x="9" y="3" width="6" height="12" rx="3"/><path d="M5 11v1a7 7 0 0 0 14 0v-1m-7 8v3m-3 0h6"/></>,
  image: <><rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="8" cy="9" r="1"/><path d="m4 17 5-4 4 3 4-5 4 5"/></>,
  logout: <path d="M10 4H5v16h5m3-13 5 5-5 5m-5-5h12"/>,
  reply: <path d="m9 10 4-4m-4 4 4 4m-4-4h6a5 5 0 0 1 5 5v2"/>,
  spark: <path d="M12 2c1 6 4 9 10 10-6 1-9 4-10 10-1-6-4-9-10-10 6-1 9-4 10-10Z"/>,
  compass: <><circle cx="12" cy="12" r="9"/><path d="m15.5 8.5-2 5-5 2 2-5z"/></>,
}

export function Icon({ name, size = 20 }) {
  return (
    <svg aria-hidden="true" width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round">
      {paths[name] ?? paths.chat}
    </svg>
  )
}

export function Shrimp() {
  return (
    <svg aria-hidden="true" width="29" height="29" viewBox="0 0 40 40" fill="none" stroke="currentColor" strokeWidth="2.25" strokeLinecap="round" strokeLinejoin="round">
      <path d="M10 20c0-6 4-10 10-10 7 0 12 5 12 11S27 32 21 32c-4 0-7-2-8-5l4-4c1 2 3 3 5 2s2-3 1-4c-1-2-4-2-6-1l-4 2H8l2-2Z"/>
      <path d="M11 15c-1-4-3-6-6-7m9 4c1-3 0-6-2-8m13 8-2 5m8 1-5 2m4 8-5-2m-4 6-1-4m-7-1-5 4 5 1 1 4 4-4"/>
      <circle cx="16.5" cy="15.5" r="1" fill="currentColor" stroke="none"/>
    </svg>
  )
}

export function IconButton({ icon, label, onClick, active, className = '', size, expanded, disabled }) {
  return (
    <button
      type="button"
      className={`icon-btn ${className}`}
      aria-label={label}
      title={label}
      aria-pressed={active}
      aria-expanded={expanded}
      disabled={disabled}
      onClick={onClick}
    >
      <Icon name={icon} size={size} />
    </button>
  )
}

export function Avatar({ person, size = 44, status = false }) {
  const [failedUrl, setFailedUrl] = useState('')
  const name = person?.name || person?.displayName || 'User'
  const avatarUrl = person?.avatarURL || person?.photoUrl || ''
  const initials = name
    .split(' ')
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]?.toUpperCase())
    .join('') || 'U'

  return (
    <span className={`avatar ${person?.tone ?? 'violet'}`} style={{ width: size, height: size }} aria-hidden="true">
      {avatarUrl && failedUrl !== avatarUrl ? (
        <img src={avatarUrl} alt="" onError={() => setFailedUrl(avatarUrl)} />
      ) : person?.glyph ? (
        <Icon name={person.glyph} size={Math.round(size * 0.45)} />
      ) : (
        initials
      )}
      {status && person?.online && <i className="presence" />}
    </span>
  )
}

export function Modal({ title, onClose, children, wide = false }) {
  const ref = useRef(null)
  useEffect(() => {
    const dialog = ref.current
    dialog?.showModal()
    return () => dialog?.close()
  }, [])
  return (
    <dialog
      ref={ref}
      aria-labelledby="dialog-title"
      className={`modal ${wide ? 'modal-wide' : ''}`}
      onCancel={(event) => {
        event.preventDefault()
        onClose()
      }}
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
    >
      <div className="modal-body">
        <div className="flex items-center justify-between gap-3">
          <h2 id="dialog-title">{title}</h2>
          <IconButton icon="close" label="Close dialog" onClick={onClose} />
        </div>
        {children}
      </div>
    </dialog>
  )
}

