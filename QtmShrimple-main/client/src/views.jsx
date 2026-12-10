import { useRef, useState } from 'react'
import { GoogleLogin } from '@react-oauth/google'
import { Avatar, Icon, IconButton, Shrimp } from './ui.jsx'
import { authService } from './services/authService.js'
import { GOOGLE_CLIENT_ID } from './config/env.js'

export const sections = [
  { id: 'chat', label: 'Messages', description: 'Stay close, wherever you are.', icon: 'chat' },
  { id: 'feed', label: 'Social Feed', description: 'See what your friends are sharing.', icon: 'feed', tabs: ['For you', 'Following', 'Discover'] },
  { id: 'people', label: 'Friends', description: 'Keep up with your people.', icon: 'people', tabs: ['All friends', 'Requests'] },
  { id: 'bookmark', label: 'Saved Posts', description: 'Come back to what you love.', icon: 'bookmark', tabs: ['All saved'] },
  { id: 'play', label: 'Video Feed', description: 'Watch what’s new in your circle.', icon: 'play', tabs: ['All videos'] },
  { id: 'bell', label: 'Notifications', description: 'Catch up on what you missed.', icon: 'bell', tabs: ['All activity'] },
  { id: 'settings', label: 'Settings', description: 'Make Shrimple yours.', icon: 'settings', tabs: ['Appearance', 'Privacy', 'Language', 'Account'] },
  { id: 'profile', label: 'Profile', description: 'Your corner of Shrimple.', icon: 'people', tabs: ['Overview'] },
]

export function Empty({ icon, title, children }) {
  return (
    <div className="empty">
      <div className="empty-icon"><Icon name={icon} size={24} /></div>
      <h2>{title}</h2>
      <p className="muted">{children}</p>
    </div>
  )
}

const formatRelativeTime = (value) => {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' }).format(date)
}

export function Feed({
  view,
  tab,
  query,
  posts,
  savedIds,
  currentUserId,
  onCreatePost,
  onLikePost,
  onCommentPost,
  onToggleSave,
  onImage,
  onShare,
  onProfile,
}) {
  const [thread, setThread] = useState(null)
  const [comment, setComment] = useState('')
  const [newContent, setNewContent] = useState('')
  const [mediaFile, setMediaFile] = useState(null)
  const [submitting, setSubmitting] = useState(false)
  const postFileRef = useRef(null)

  const filtered = posts.filter((post) => {
    const id = post._id
    if (view === 'bookmark' && !savedIds.includes(id)) return false
    if (view === 'play') {
      const hasVideo = post.media?.some((m) => m.type === 'video' || m.resourceType === 'video' || /\.(mp4|webm|mov)$/i.test(m.url || ''))
      if (!hasVideo) return false
    }
    if (view === 'feed' && tab === 'Following' && post.author?._id === currentUserId) return false
    const authorName = post.author?.displayName || post.author?.name || ''
    const text = `${post.content || ''} ${authorName}`.toLowerCase()
    return text.includes(query.toLowerCase())
  })

  async function handleCreate(e) {
    e.preventDefault()
    if (!newContent.trim() && !mediaFile) return
    setSubmitting(true)
    try {
      await onCreatePost({ content: newContent.trim(), file: mediaFile })
      setNewContent('')
      setMediaFile(null)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="content-stack">
      {view === 'feed' && (
        <form className="surface post" onSubmit={handleCreate}>
          <textarea
            className="field"
            rows={2}
            placeholder="Share something with your friends…"
            value={newContent}
            onChange={(e) => setNewContent(e.target.value)}
          />
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <input
                ref={postFileRef}
                type="file"
                accept="image/*,video/*"
                hidden
                onChange={(e) => {
                  const f = e.target.files?.[0]
                  if (f) setMediaFile(f)
                  e.target.value = ''
                }}
              />
              <button type="button" className="secondary" onClick={() => postFileRef.current?.click()}>
                <Icon name="image" size={17} />
                {mediaFile ? mediaFile.name : 'Add photo / video'}
              </button>
              {mediaFile && (
                <IconButton icon="close" label="Remove attachment" size={16} onClick={() => setMediaFile(null)} />
              )}
            </div>
            <button className="primary" disabled={submitting || (!newContent.trim() && !mediaFile)}>
              {submitting ? 'Posting…' : 'Post'}
            </button>
          </div>
        </form>
      )}

      {!filtered.length ? (
        <Empty
          icon={view === 'bookmark' ? 'bookmark' : view === 'play' ? 'play' : 'search'}
          title={query ? 'No matching posts' : view === 'bookmark' ? 'No saved posts yet' : view === 'play' ? 'No videos yet' : 'No posts yet'}
        >
          {query ? 'Try another name or keyword.' : view === 'bookmark' ? 'Save a post from your feed to find it here.' : 'Posts from you and your friends will appear here.'}
        </Empty>
      ) : (
        filtered.map((post) => {
          const author = post.author || { displayName: 'Unknown' }
          const authorIdentity = {
            _id: author._id,
            name: author.displayName || author.username || 'User',
            avatarURL: author.avatarURL,
            username: author.username,
            bio: author.bio,
          }
          const likesArr = Array.isArray(post.likes) ? post.likes : []
          const isLiked = likesArr.some((id) => (typeof id === 'string' ? id : id?._id) === currentUserId)
          const isSaved = savedIds.includes(post._id)
          const commentsArr = Array.isArray(post.comments) ? post.comments : []
          const mediaList = Array.isArray(post.media) && post.media.length > 0
            ? post.media
            : post.image
              ? [{ url: post.image, type: 'image' }]
              : []

          return (
            <article className="surface post" id={`post-${post._id}`} key={post._id}>
              <button type="button" className="flex min-h-11 items-center gap-3 text-left" onClick={() => onProfile(authorIdentity)}>
                <Avatar person={authorIdentity} />
                <span>
                  <strong>{authorIdentity.name}</strong>
                  <span className="muted block">{formatRelativeTime(post.createdAt)}</span>
                </span>
              </button>
              {post.content && <p>{post.content}</p>}
              {mediaList.map((m, idx) =>
                m.type === 'video' || m.resourceType === 'video' ? (
                  <video key={idx} className="w-full rounded-xl max-h-96" controls src={m.url} />
                ) : (
                  <button key={idx} type="button" className="post-image" onClick={() => onImage(authorIdentity.name, m.url)}>
                    <img src={m.url} alt="Post attachment" />
                  </button>
                )
              )}
              <div className="post-actions">
                <button className="text-button" aria-pressed={isLiked} onClick={() => onLikePost(post._id)}>
                  <Icon name="heart" />{likesArr.length}
                </button>
                <button
                  className="text-button"
                  aria-expanded={thread === post._id}
                  onClick={() => {
                    setThread(thread === post._id ? null : post._id)
                    setComment('')
                  }}
                >
                  <Icon name="chat" />{commentsArr.length}
                </button>
                <IconButton icon="share" label="Share post" onClick={() => onShare(post)} />
                <IconButton icon="bookmark" label="Save post" className="ml-auto" active={isSaved} onClick={() => onToggleSave(post._id)} />
              </div>
              {thread === post._id && (
                <div className="grid gap-3 border-t border-[var(--line)] pt-4">
                  {commentsArr.map((c, index) => (
                    <p className="muted" key={c._id || index}>
                      <strong className="text-[var(--text)] mr-2">{c.user?.displayName || c.author?.displayName || 'User'}:</strong>
                      {c.text}
                    </p>
                  ))}
                  <form
                    className="flex gap-2"
                    onSubmit={async (event) => {
                      event.preventDefault()
                      if (!comment.trim()) return
                      await onCommentPost(post._id, comment.trim())
                      setComment('')
                    }}
                  >
                    <input
                      className="field min-w-0 flex-1"
                      aria-label="Comment"
                      placeholder="Write a comment…"
                      value={comment}
                      onChange={(event) => setComment(event.target.value)}
                    />
                    <button className="primary" disabled={!comment.trim()}>Post</button>
                  </form>
                </div>
              )}
            </article>
          )
        })
      )}
    </div>
  )
}

export function Friends({ tab, query, message, profile, requests, respond, friends, onSendRequest }) {
  const isRequests = tab === 'Requests'
  const [usernameQuery, setUsernameQuery] = useState('')
  const [sending, setSending] = useState(false)

  const list = (isRequests ? requests : friends).filter((person) =>
    (person.name || person.displayName || '').toLowerCase().includes(query.toLowerCase())
  )

  async function handleAddFriend(e) {
    e.preventDefault()
    if (!usernameQuery.trim()) return
    setSending(true)
    try {
      await onSendRequest(usernameQuery.trim())
      setUsernameQuery('')
    } finally {
      setSending(false)
    }
  }

  return (
    <div className="content-stack">
      <form className="surface settings-card" onSubmit={handleAddFriend}>
        <h3>Add friend by username</h3>
        <div className="flex gap-2">
          <input
            className="field min-w-0 flex-1"
            placeholder="Enter username (e.g. john_doe)"
            value={usernameQuery}
            onChange={(e) => setUsernameQuery(e.target.value)}
          />
          <button className="primary" disabled={sending || !usernameQuery.trim()}>
            {sending ? 'Sending…' : 'Send request'}
          </button>
        </div>
      </form>

      {list.length ? (
        <div className="surface divide-y divide-[var(--line)] px-4">
          {list.map((person) => (
            <div className="flex flex-wrap items-center gap-2 py-3" key={person.requestId || person.id}>
              <button className="mr-auto flex min-h-11 items-center gap-3 text-left" onClick={() => profile(person)}>
                <Avatar person={person} status />
                <span>
                  <strong>{person.name}</strong>
                  <span className="muted block">{person.online ? 'Online' : person.username ? `@${person.username}` : 'Offline'}</span>
                </span>
              </button>
              {isRequests ? (
                <>
                  <button className="primary" onClick={() => respond(person.requestId, true)}>Accept</button>
                  <button className="secondary" onClick={() => respond(person.requestId, false)}>Decline</button>
                </>
              ) : (
                <IconButton icon="chat" label={`Message ${person.name}`} onClick={() => message(person.id)} />
              )}
            </div>
          ))}
        </div>
      ) : (
        <Empty icon="people" title={query ? 'No matching people' : isRequests ? 'No pending requests' : 'No friends yet'}>
          {query ? 'Try searching for another name.' : isRequests ? 'New friend requests will show up here.' : 'Add friends by username above.'}
        </Empty>
      )}
    </div>
  )
}

export function Profile({ person, own, onEdit, onMessage }) {
  return (
    <div className="content-stack">
      <article className="surface overflow-hidden">
        <div className="profile-cover"><Icon name="spark" size={48} /></div>
        <div className="grid gap-4 p-5 sm:p-7">
          <Avatar person={person} size={78} status />
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2>{person.name}</h2>
              <p className="muted">
                {person.username ? `@${person.username} · ` : ''}
                {person.online ? 'Online' : 'Offline'}
              </p>
            </div>
            <button className="primary" onClick={own ? onEdit : onMessage}>
              {own ? 'Edit profile' : 'Message'}
            </button>
          </div>
          <p className="muted">{person.bio || (own ? 'This is how your friends see you on Shrimple.' : 'Friends on Shrimple.')}</p>
        </div>
      </article>
    </div>
  )
}

export function Settings({ tab, light, setLight, privacy, setPrivacy, language, setLanguage, onEdit, onSignOut }) {
  return (
    <div className="content-stack">
      <section className="surface settings-card">
        <h2>{tab}</h2>
        {tab === 'Appearance' && (
          <>
            <p className="muted">Choose a theme that’s comfortable for you.</p>
            <div className="grid grid-cols-2 gap-3">
              {[false, true].map((value) => (
                <button
                  type="button"
                  className="theme-option"
                  aria-pressed={light === value}
                  key={String(value)}
                  onClick={() => setLight(value)}
                >
                  <Icon name={value ? 'sun' : 'moon'} />
                  {value ? 'Light' : 'Dark'}
                  {light === value && <Icon name="check" size={16} />}
                </button>
              ))}
            </div>
          </>
        )}
        {tab === 'Privacy' && (
          <label className="flex cursor-pointer items-center justify-between gap-4 py-2">
            <span>
              <strong>Anti-peep mode</strong>
              <span className="muted block">Hide conversation previews and blur messages until you reveal them.</span>
            </span>
            <input
              type="checkbox"
              role="switch"
              className="switch"
              checked={privacy}
              onChange={(event) => setPrivacy(event.target.checked)}
            />
          </label>
        )}
        {tab === 'Language' && (
          <label className="grid gap-2">
            <span>Preferred language</span>
            <select className="field" value={language} onChange={(event) => setLanguage(event.target.value)}>
              <option value="English">English</option>
              <option value="Tiếng Việt">Tiếng Việt</option>
            </select>
            <span className="muted">Your preference is saved to your account.</span>
          </label>
        )}
        {tab === 'Account' && (
          <div className="flex flex-wrap gap-3">
            <button className="secondary" onClick={onEdit}>Edit profile</button>
            <button className="secondary" onClick={onSignOut}><Icon name="logout" />Sign out</button>
          </div>
        )}
      </section>
    </div>
  )
}

const authTitles = {
  signin: 'Welcome back',
  signup: 'Create your account',
  forgot: 'Reset your password',
  otp: 'Check your email',
  resetPass: 'Set new password',
  profile: 'Complete your profile',
}

export function Auth({ initialStep = 'signin', onAuthenticated }) {
  const [step, setStep] = useState(initialStep)
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [username, setUsername] = useState('')
  const [code, setCode] = useState('')
  const [pass, setPass] = useState('')
  const [pendingToken, setPendingToken] = useState('')
  const [otpMode, setOtpMode] = useState('email-signup') // 'email-signup' | 'google-signup' | 'forgot'
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')
  const [loading, setLoading] = useState(false)

  function go(next) {
    setError('')
    setInfo('')
    setStep(next)
  }

  async function submit(event) {
    event.preventDefault()
    setError('')
    setInfo('')
    setLoading(true)
    try {
      if (step === 'signin') {
        const res = await authService.signIn(email.trim(), pass)
        const user = res.user || (await authService.fetchMe())
        if (user && user.isProfileComplete === false) {
          onAuthenticated(res.accessToken, user, true)
        } else {
          onAuthenticated(res.accessToken, user, false)
        }
      } else if (step === 'signup') {
        const res = await authService.signUp({ fullName: fullName.trim(), email: email.trim(), password: pass })
        if (res.requiresOtp) {
          setPendingToken(res.pendingToken)
          setOtpMode('email-signup')
          setCode('')
          setStep('otp')
          setInfo(res.message || 'Verification code sent to your email.')
        } else if (res.accessToken) {
          onAuthenticated(res.accessToken, res.user, res.user?.isProfileComplete === false)
        }
      } else if (step === 'forgot') {
        const res = await authService.forgotPassword(email.trim())
        setOtpMode('forgot')
        setCode('')
        setStep('otp')
        setInfo(res.message || 'Verification code sent to your email.')
      } else if (step === 'otp') {
        if (otpMode === 'forgot') {
          await authService.verifyOtp(email.trim(), code.trim())
          setPass('')
          setStep('resetPass')
        } else if (otpMode === 'google-signup') {
          const res = await authService.verifyGoogleOtp(pendingToken, code.trim())
          onAuthenticated(res.accessToken, res.user, res.user?.isProfileComplete === false)
        } else {
          const res = await authService.verifyEmailSignupOtp(pendingToken, code.trim())
          onAuthenticated(res.accessToken, res.user, res.user?.isProfileComplete === false)
        }
      } else if (step === 'resetPass') {
        await authService.resetPassword(email.trim(), code.trim(), pass)
        setPass('')
        setStep('signin')
        setInfo('Password updated. You can sign in now.')
      } else if (step === 'profile') {
        const res = await authService.completeProfile({
          displayName: fullName.trim(),
          username: username.trim().toLowerCase(),
          gender: 'other',
        })
        onAuthenticated(null, res.user, false)
      }
    } catch (err) {
      setError(err.response?.data?.message || err.message || 'Something went wrong.')
    } finally {
      setLoading(false)
    }
  }

  async function handleResend() {
    setError('')
    setInfo('')
    try {
      if (otpMode === 'google-signup') {
        await authService.resendGoogleOtp(pendingToken)
      } else if (otpMode === 'email-signup') {
        await authService.resendEmailSignupOtp(pendingToken)
      } else {
        await authService.forgotPassword(email.trim())
      }
      setInfo('A new verification code was sent.')
    } catch (err) {
      setError(err.response?.data?.message || 'Could not resend code.')
    }
  }

  async function handleGoogleSuccess(credentialResponse) {
    if (!credentialResponse?.credential) return
    setError('')
    setLoading(true)
    try {
      const res = await authService.googleLogin(credentialResponse.credential)
      if (res.requiresOtp) {
        setPendingToken(res.pendingToken)
        setEmail(res.email || '')
        setOtpMode('google-signup')
        setCode('')
        setStep('otp')
        setInfo(res.message || 'Verification code sent to your email.')
      } else {
        onAuthenticated(res.accessToken, res.user, res.user?.isProfileComplete === false)
      }
    } catch (err) {
      setError(err.response?.data?.message || 'Google sign-in failed.')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="auth-page">
      <div className="auth-brand">
        <span className="brand"><Shrimp /></span>
        <span>Shrimple<span className="muted">Stay close, wherever you are.</span></span>
      </div>
      <section className="surface auth-card">
        <h1>{authTitles[step]}</h1>
        <p className="muted">
          {step === 'otp'
            ? `Enter the 6-digit code sent to ${email || 'your email'}.`
            : step === 'profile'
              ? 'Choose your display name and unique username.'
              : 'Sign in or create an account to connect with friends.'}
        </p>

        <form onSubmit={submit} className="grid gap-4">
          {step === 'signup' && (
            <label>
              Full name
              <input
                className="field"
                type="text"
                placeholder="Jordan Lee"
                required
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
              />
            </label>
          )}
          {['signin', 'signup', 'forgot'].includes(step) && (
            <label>
              Email address
              <input
                className="field"
                type="email"
                autoComplete="email"
                placeholder="you@example.com"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </label>
          )}
          {['signin', 'signup', 'resetPass'].includes(step) && (
            <label>
              {step === 'resetPass' ? 'New password' : 'Password'}
              <input
                className="field"
                type="password"
                autoComplete={step === 'signin' ? 'current-password' : 'new-password'}
                minLength={6}
                placeholder="At least 6 characters"
                required
                value={pass}
                onChange={(e) => setPass(e.target.value)}
              />
            </label>
          )}
          {step === 'otp' && (
            <label>
              Verification code
              <input
                className="field"
                type="text"
                autoComplete="one-time-code"
                inputMode="numeric"
                pattern="[0-9]{6}"
                maxLength={6}
                placeholder="123456"
                required
                value={code}
                onChange={(e) => setCode(e.target.value)}
              />
            </label>
          )}
          {step === 'profile' && (
            <>
              <label>
                Display name
                <input className="field" required maxLength={40} value={fullName} onChange={(e) => setFullName(e.target.value)} />
              </label>
              <label>
                Username
                <input className="field" required maxLength={30} placeholder="jordan_lee" value={username} onChange={(e) => setUsername(e.target.value)} />
              </label>
            </>
          )}

          {error && <p role="alert" className="error">{error}</p>}
          {info && <p className="text-[var(--green)]">{info}</p>}

          {step === 'signin' && (
            <button className="link-button justify-self-end" type="button" onClick={() => go('forgot')}>
              Forgot password?
            </button>
          )}
          {step === 'otp' && (
            <button className="link-button justify-self-end" type="button" onClick={handleResend}>
              Resend code
            </button>
          )}

          <button className="primary" disabled={loading}>
            {loading
              ? 'Please wait…'
              : step === 'signin'
                ? 'Sign in'
                : step === 'signup'
                  ? 'Sign up'
                  : step === 'forgot'
                    ? 'Send code'
                    : step === 'otp'
                      ? 'Verify code'
                      : step === 'resetPass'
                        ? 'Reset password'
                        : 'Finish profile'}
          </button>
        </form>

        {['signin', 'signup'].includes(step) && GOOGLE_CLIENT_ID && (
          <div className="flex justify-center">
            <GoogleLogin onSuccess={handleGoogleSuccess} onError={() => setError('Google sign-in failed.')} theme="filled_black" shape="pill" />
          </div>
        )}

        {step !== 'profile' && (
          <div className="flex flex-wrap justify-between gap-2">
            <button type="button" className="link-button" onClick={() => go(step === 'signin' ? 'signup' : 'signin')}>
              {step === 'signin' ? 'Create an account' : 'Back to sign in'}
            </button>
          </div>
        )}
      </section>
    </div>
  )
}

