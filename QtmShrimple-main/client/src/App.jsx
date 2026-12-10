import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { io } from 'socket.io-client'
import api from './lib/axios.js'
import { SOCKET_URL } from './config/env.js'
import { authService } from './services/authService.js'
import { chatService } from './services/chatService.js'
import { friendService } from './services/friendService.js'
import { useAuthStore } from './stores/useAuthStore.js'
import { Avatar, Icon, IconButton, Modal, Shrimp } from './ui.jsx'
import { Auth, Empty, Feed, Friends, Profile, sections, Settings } from './views.jsx'

const emojis = ['😊', '❤️', '🔥', '✨', '👍', '😂', '👀', '🎉']

const formatTime = (value) => {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit' }).format(date)
}

const dayLabel = () => new Intl.DateTimeFormat('en', { month: 'short', day: 'numeric' }).format(new Date())

const mapFriend = (u, onlineSet) => ({
  id: u._id,
  _id: u._id,
  name: u.displayName || u.username || 'User',
  displayName: u.displayName,
  username: u.username,
  avatarURL: u.avatarURL,
  bio: u.bio,
  online: onlineSet.has(u._id),
})

const mapConversation = (c, myId, onlineSet) => {
  const participants = (c.participants || []).map((p) => ({
    _id: p._id || p.userId?._id || p.userId,
    displayName: p.displayName || p.userId?.displayName || 'User',
    avatarURL: p.avatarURL || p.userId?.avatarURL || null,
    username: p.username || p.userId?.username || null,
  }))
  const other = !c.isGroup ? participants.find((p) => p._id !== myId) || participants[0] : null
  const unreadMap = c.unreadCounts || {}
  const unread = Number(unreadMap[myId] || 0)
  const lastContent = c.lastMessage?.content || (c.lastMessage?.imgUrl ? 'Sent an image' : c.lastMessage?.fileUrl ? 'Sent an attachment' : '')
  const lastSenderId = c.lastMessage?.senderId?._id || c.lastMessage?.senderId
  const preview = lastContent ? (lastSenderId === myId ? `You: ${lastContent}` : lastContent) : ''

  return {
    id: c._id,
    _id: c._id,
    group: !!c.isGroup,
    name: c.isGroup ? c.group?.name || c.groupName || 'Group' : other?.displayName || 'Conversation',
    avatarURL: c.isGroup ? c.group?.avatarURL || null : other?.avatarURL || null,
    glyph: c.isGroup ? 'people' : undefined,
    tone: c.isGroup ? 'teal' : 'violet',
    online: !c.isGroup && other?._id ? onlineSet.has(other._id) : false,
    otherUserId: other?._id,
    participants,
    preview,
    time: formatTime(c.lastMessageAt || c.updatedAt),
    unread,
  }
}

export default function App() {
  const [booting, setBooting] = useState(true)
  const [user, setUser] = useState(null)
  const [needsProfile, setNeedsProfile] = useState(false)
  const [onlineUserIds, setOnlineUserIds] = useState([])

  const [view, setView] = useState('chat')
  const [selected, setSelected] = useState('')
  const [mobileOpen, setMobileOpen] = useState(false)
  const [tab, setTab] = useState('All')
  const [query, setQuery] = useState('')

  const [rawConversations, setRawConversations] = useState([])
  const [messagesByConvo, setMessagesByConvo] = useState({})
  const [drafts, setDrafts] = useState({})
  const [friendsRaw, setFriendsRaw] = useState([])
  const [requestsRaw, setRequestsRaw] = useState([])
  const [posts, setPosts] = useState([])
  const [savedIds, setSavedIds] = useState([])
  const [notificationsList, setNotificationsList] = useState([])

  const [overlay, setOverlay] = useState(null)
  const [popup, setPopup] = useState('')
  const [toast, setToast] = useState('')
  const [reply, setReply] = useState(null)
  const [light, setLight] = useState(() => localStorage.getItem('shrimple-theme') === 'light')
  const [privacy, setPrivacy] = useState(false)
  const [reveal, setReveal] = useState(false)
  const [language, setLanguage] = useState('English')
  const [muted, setMuted] = useState([])
  const [person, setPerson] = useState(null)
  const [formName, setFormName] = useState('')
  const [groupChoices, setGroupChoices] = useState([])
  const [mic, setMic] = useState(true)
  const [camera, setCamera] = useState(true)
  const [sharePost, setSharePost] = useState(null)
  const [media, setMedia] = useState(null)

  const search = useRef(null)
  const fileInput = useRef(null)
  const composer = useRef(null)
  const timeline = useRef(null)
  const toastTimer = useRef(0)
  const socketRef = useRef(null)
  const timelineKey = useRef('')

  const onlineSet = useMemo(() => new Set(onlineUserIds), [onlineUserIds])
  const myId = user?._id || ''

  const me = useMemo(
    () => ({
      _id: myId,
      name: user?.displayName || user?.username || 'Me',
      displayName: user?.displayName,
      username: user?.username,
      avatarURL: user?.avatarURL,
      bio: user?.bio,
      online: true,
    }),
    [user, myId]
  )

  const threadList = useMemo(
    () => rawConversations.map((c) => mapConversation(c, myId, onlineSet)),
    [rawConversations, myId, onlineSet]
  )

  const friends = useMemo(() => friendsRaw.map((f) => mapFriend(f, onlineSet)), [friendsRaw, onlineSet])

  const requests = useMemo(
    () =>
      requestsRaw.map((r) => ({
        requestId: r._id,
        id: r.from?._id || r._id,
        name: r.from?.displayName || r.from?.username || 'User',
        username: r.from?.username,
        avatarURL: r.from?.avatarURL,
        online: onlineSet.has(r.from?._id),
      })),
    [requestsRaw, onlineSet]
  )

  const section = sections.find((item) => item.id === view) ?? sections[0]
  const current = threadList.find((item) => item.id === selected) ?? threadList[0] ?? null
  const currentMembers = current ? current.participants.filter((p) => p._id !== myId) : []
  const messages = current ? messagesByConvo[current.id] ?? [] : []
  const draft = current ? drafts[current.id] ?? '' : ''

  const unreadThreads = threadList.filter((t) => t.unread > 0).length
  const unreadNotifs = notificationsList.filter((n) => !n.isRead).length

  const chatRows = threadList.filter(
    (item) =>
      (tab !== 'Unread' || item.unread > 0) &&
      (tab !== 'Groups' || item.group) &&
      `${item.name} ${privacy ? '' : item.preview}`.toLowerCase().includes(query.trim().toLowerCase())
  )

  function notify(text) {
    setToast(text)
    window.clearTimeout(toastTimer.current)
    toastTimer.current = window.setTimeout(() => setToast(''), 3000)
  }

  useEffect(() => {
    localStorage.setItem('shrimple-theme', light ? 'light' : 'dark')
  }, [light])

  const loadWorkspaceData = useCallback(async () => {
    const [convRes, friendsRes, reqRes, postsRes, savedRes, notifRes] = await Promise.allSettled([
      chatService.fetchConversations(),
      friendService.getFriends(),
      friendService.getFriendRequests(),
      api.get('/api/posts?limit=20'),
      api.get('/api/users/saved-posts'),
      api.get('/api/notifications'),
    ])

    if (convRes.status === 'fulfilled') {
      const convos = convRes.value?.conversations || []
      setRawConversations(convos)
      if (convos.length > 0) {
        setSelected((prev) => prev || convos[0]._id)
      }
    }
    if (friendsRes.status === 'fulfilled') {
      setFriendsRaw(friendsRes.value?.friends || [])
    }
    if (reqRes.status === 'fulfilled') {
      setRequestsRaw(reqRes.value?.received || [])
    }
    if (postsRes.status === 'fulfilled') {
      setPosts(postsRes.value?.data?.posts || [])
    }
    if (savedRes.status === 'fulfilled') {
      const savedList = savedRes.value?.data?.savedPosts || savedRes.value?.data || []
      setSavedIds(Array.isArray(savedList) ? savedList.map((p) => (typeof p === 'string' ? p : p._id)) : [])
    }
    if (notifRes.status === 'fulfilled') {
      setNotificationsList(Array.isArray(notifRes.value?.data) ? notifRes.value.data : [])
    }
  }, [])

  // Bootstrap existing session
  useEffect(() => {
    let active = true
    async function init() {
      try {
        const storedToken = useAuthStore.getState().accessToken || localStorage.getItem('accessToken')
        if (!storedToken) {
          const newToken = await authService.refresh().catch(() => null)
          if (newToken) {
            useAuthStore.getState().setAccessToken(newToken)
            localStorage.setItem('accessToken', newToken)
          }
        }
        const tokenNow = useAuthStore.getState().accessToken || localStorage.getItem('accessToken')
        if (tokenNow) {
          useAuthStore.getState().setAccessToken(tokenNow)
          const fetchedUser = await authService.fetchMe()
          if (active && fetchedUser) {
            setUser(fetchedUser)
            setNeedsProfile(fetchedUser.isProfileComplete === false)
            await loadWorkspaceData()
          }
        }
      } catch {
        useAuthStore.getState().clearState()
        localStorage.removeItem('accessToken')
      } finally {
        if (active) setBooting(false)
      }
    }
    init()
    return () => {
      active = false
    }
  }, [loadWorkspaceData])

  // Socket.IO connection
  useEffect(() => {
    const token = useAuthStore.getState().accessToken || localStorage.getItem('accessToken')
    if (!user || needsProfile || !token) return

    const socket = io(SOCKET_URL, {
      auth: { token },
      withCredentials: true,
    })
    socketRef.current = socket

    socket.on('getOnlineUsers', (ids) => {
      if (Array.isArray(ids)) setOnlineUserIds(ids)
    })

    socket.on('newMessage', (msg) => {
      if (!msg?.conversationId) return
      setMessagesByConvo((prev) => {
        const existing = prev[msg.conversationId] || []
        if (existing.some((m) => m._id === msg._id)) return prev
        return { ...prev, [msg.conversationId]: [...existing, msg] }
      })
      setRawConversations((prev) => {
        const idx = prev.findIndex((c) => c._id === msg.conversationId)
        if (idx === -1) {
          chatService.fetchConversations().then((r) => setRawConversations(r?.conversations || [])).catch(() => {})
          return prev
        }
        const target = prev[idx]
        const updated = {
          ...target,
          lastMessage: msg,
          lastMessageAt: msg.createdAt || new Date().toISOString(),
          unreadCounts: {
            ...(target.unreadCounts || {}),
            [user._id]: selected === msg.conversationId ? 0 : Number(target.unreadCounts?.[user._id] || 0) + 1,
          },
        }
        return [updated, ...prev.filter((c) => c._id !== msg.conversationId)]
      })
    })

    socket.on('messageUpdated', (updatedMsg) => {
      if (!updatedMsg?.conversationId) return
      setMessagesByConvo((prev) => ({
        ...prev,
        [updatedMsg.conversationId]: (prev[updatedMsg.conversationId] || []).map((m) =>
          m._id === updatedMsg._id ? updatedMsg : m
        ),
      }))
    })

    socket.on('newConversation', (conv) => {
      if (!conv?._id) return
      setRawConversations((prev) => (prev.some((c) => c._id === conv._id) ? prev : [conv, ...prev]))
    })

    socket.on('newNotification', (notif) => {
      if (!notif?._id) return
      setNotificationsList((prev) => (prev.some((n) => n._id === notif._id) ? prev : [notif, ...prev]))
    })

    return () => {
      socket.disconnect()
      socketRef.current = null
    }
  }, [user, needsProfile, selected])

  // Load messages when selected conversation changes
  useEffect(() => {
    if (!selected || !user || needsProfile) return
    let active = true
    chatService
      .fetchMessage(selected, null, 30)
      .then(({ messages: msgs }) => {
        if (active) {
          setMessagesByConvo((prev) => ({ ...prev, [selected]: msgs || [] }))
        }
      })
      .catch(() => {})
    chatService.markAsRead(selected).catch(() => {})
    setRawConversations((prev) =>
      prev.map((c) => (c._id === selected ? { ...c, unreadCounts: { ...(c.unreadCounts || {}), [user._id]: 0 } } : c))
    )
    return () => {
      active = false
    }
  }, [selected, user, needsProfile])

  // Keyboard shortcuts
  useEffect(() => {
    function shortcut(event) {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        if (overlay || !user || needsProfile) return
        event.preventDefault()
        setMobileOpen(false)
        window.requestAnimationFrame(() => search.current?.focus())
      }
      if (event.key === 'Escape' && popup) setPopup('')
    }
    document.addEventListener('keydown', shortcut)
    return () => document.removeEventListener('keydown', shortcut)
  }, [overlay, user, needsProfile, popup])

  // Auto-scroll timeline
  useEffect(() => {
    const nextKey = `${selected}:${messages.length}:${mobileOpen}:${view}`
    const previousKey = timelineKey.current
    timelineKey.current = nextKey
    if (!previousKey || previousKey === nextKey) return
    if (timeline.current) timeline.current.scrollTop = timeline.current.scrollHeight
  }, [selected, messages.length, mobileOpen, view])

  useEffect(() => () => window.clearTimeout(toastTimer.current), [])

  async function handleAuthenticated(accessToken, authUser, profileIncomplete) {
    if (accessToken) {
      useAuthStore.getState().setAccessToken(accessToken)
      localStorage.setItem('accessToken', accessToken)
    }
    const resolvedUser = authUser || (await authService.fetchMe())
    setUser(resolvedUser)
    setNeedsProfile(!!profileIncomplete)
    if (!profileIncomplete) {
      await loadWorkspaceData()
    }
  }

  async function handleSignOut() {
    try {
      await authService.signOut()
    } catch {
      // ignore
    }
    useAuthStore.getState().clearState()
    localStorage.removeItem('accessToken')
    socketRef.current?.disconnect()
    setUser(null)
    setNeedsProfile(false)
    setRawConversations([])
    setMessagesByConvo({})
    setPopup('')
  }

  function navigate(next) {
    setView(next)
    setQuery('')
    setPopup('')
    setMobileOpen(false)
    setTab(next === 'chat' ? 'All' : sections.find((item) => item.id === next)?.tabs?.[0] ?? '')
    if (next === 'profile') setPerson(me)
  }

  function openThread(id) {
    if (view !== 'chat') {
      setQuery('')
      setTab('All')
    }
    setView('chat')
    setSelected(id)
    setMobileOpen(true)
    setPopup('')
    setOverlay(null)
    setReply(null)
    setReveal(false)
  }

  async function openThreadWithFriend(friendId) {
    const existing = threadList.find((t) => !t.group && t.otherUserId === friendId)
    if (existing) {
      openThread(existing.id)
      return
    }
    try {
      const res = await chatService.createConversation(false, '', [], friendId)
      if (res?.conversation) {
        setRawConversations((prev) => [res.conversation, ...prev.filter((c) => c._id !== res.conversation._id)])
        openThread(res.conversation._id)
      }
    } catch (err) {
      notify(err.response?.data?.message || 'Could not open conversation')
    }
  }

  function showProfile(next) {
    navigate('profile')
    setPerson(next)
    setOverlay(null)
  }

  function showEdit() {
    setFormName(me.name)
    setOverlay('edit')
  }

  function showCall(kind) {
    setMic(true)
    setCamera(kind === 'video')
    setOverlay(kind)
  }

  function togglePopup(next) {
    setPopup((prev) => (prev === next ? '' : next))
  }

  function openImage(name = 'Photo', url = '') {
    setMedia({ name, url })
    setOverlay('image')
  }

  async function send(event, attachment) {
    event?.preventDefault()
    if (!current || (!draft.trim() && !attachment)) return
    const textToSend = reply ? `> ${reply.content || 'Attachment'}\n${draft.trim()}` : draft.trim()
    setDrafts((prev) => ({ ...prev, [current.id]: '' }))
    setReply(null)
    setPopup('')

    try {
      let imageUrl
      let fileUrl
      let msgType = 'text'

      if (attachment) {
        const fd = new FormData()
        fd.append('file', attachment)
        const upRes = await api.post('/api/messages/upload', fd, {
          headers: { 'Content-Type': 'multipart/form-data' },
        })
        const uploadedUrl = upRes.data?.url
        if (attachment.type.startsWith('image/')) {
          imageUrl = uploadedUrl
          msgType = 'image'
        } else {
          fileUrl = uploadedUrl
          msgType = attachment.type.startsWith('video/') ? 'video' : attachment.type.startsWith('audio/') ? 'audio' : 'file'
        }
      }

      const res = current.group
        ? await chatService.sendGroupMessage(current.id, textToSend, imageUrl, fileUrl, msgType)
        : await chatService.sendDirectMessage(current.otherUserId, textToSend, current.id, imageUrl, fileUrl, msgType)

      const created = res?.message
      if (created) {
        setMessagesByConvo((prev) => ({
          ...prev,
          [current.id]: [...(prev[current.id] || []), created],
        }))
        setRawConversations((prev) => {
          const target = prev.find((c) => c._id === current.id)
          if (!target) return prev
          const updated = { ...target, lastMessage: created, lastMessageAt: created.createdAt || new Date().toISOString() }
          return [updated, ...prev.filter((c) => c._id !== current.id)]
        })
      }
      composer.current?.focus()
    } catch (err) {
      notify(err.response?.data?.message || 'Could not send message')
    }
  }

  async function react(messageId, emoji) {
    setPopup('')
    try {
      const res = await chatService.reactToMessage(messageId, emoji)
      if (res?.message && current) {
        setMessagesByConvo((prev) => ({
          ...prev,
          [current.id]: (prev[current.id] || []).map((m) => (m._id === messageId ? res.message : m)),
        }))
      }
    } catch {
      notify('Could not react to message')
    }
  }

  async function handleCreatePost({ content, file }) {
    try {
      let res
      if (file) {
        const fd = new FormData()
        fd.append('content', content)
        fd.append('privacy', 'public')
        fd.append('media', file)
        res = await api.post('/api/posts/create', fd)
      } else {
        res = await api.post('/api/posts/create', { content, privacy: 'public' })
      }
      const created = res.data?.post || res.data
      if (created?._id) {
        setPosts((prev) => [created, ...prev])
        notify('Post published')
      }
    } catch (err) {
      notify(err.response?.data?.message || 'Could not publish post')
    }
  }

  async function handleLikePost(postId) {
    try {
      const res = await api.put(`/api/posts/like/${postId}`)
      const updated = res.data?.post || res.data
      if (updated?._id) {
        setPosts((prev) => prev.map((p) => (p._id === postId ? updated : p)))
      } else {
        const refreshed = await api.get('/api/posts?limit=20')
        setPosts(refreshed.data?.posts || [])
      }
    } catch {
      notify('Could not update like')
    }
  }

  async function handleCommentPost(postId, text) {
    try {
      const res = await api.put(`/api/posts/comment/${postId}`, { text })
      const updated = res.data?.post || res.data
      if (updated?._id) {
        setPosts((prev) => prev.map((p) => (p._id === postId ? updated : p)))
      } else {
        const refreshed = await api.get('/api/posts?limit=20')
        setPosts(refreshed.data?.posts || [])
      }
    } catch {
      notify('Could not post comment')
    }
  }

  async function toggleSave(postId) {
    try {
      await api.post('/api/users/toggle-save', { postId })
      const exists = savedIds.includes(postId)
      setSavedIds((prev) => (exists ? prev.filter((id) => id !== postId) : [...prev, postId]))
      notify(exists ? 'Removed from saved posts' : 'Post saved')
    } catch {
      notify('Could not update saved posts')
    }
  }

  async function changeRequest(requestId, accept) {
    try {
      if (accept) {
        await friendService.acceptRequest(requestId)
      } else {
        await friendService.declineRequest(requestId)
      }
      setRequestsRaw((prev) => prev.filter((r) => r._id !== requestId))
      if (accept) {
        const [fRes, cRes] = await Promise.all([friendService.getFriends(), chatService.fetchConversations()])
        setFriendsRaw(fRes?.friends || [])
        setRawConversations(cRes?.conversations || [])
      }
      notify(accept ? 'Friend request accepted' : 'Friend request declined')
    } catch (err) {
      notify(err.response?.data?.message || 'Action failed')
    }
  }

  async function handleSendFriendRequest(username) {
    try {
      const found = await friendService.findUserByUsername(username)
      const targetUser = found?.user || found
      if (!targetUser?._id) {
        notify('User not found')
        return
      }
      await friendService.sendRequest(targetUser._id)
      notify(`Friend request sent to ${targetUser.displayName || username}`)
    } catch (err) {
      notify(err.response?.data?.message || 'Could not send request')
    }
  }

  async function groupSubmit(event) {
    event.preventDefault()
    if (!formName.trim() || !groupChoices.length) return
    try {
      const res = await chatService.createConversation(true, formName.trim(), groupChoices)
      if (res?.conversation) {
        setRawConversations((prev) => [res.conversation, ...prev])
        setTab('All')
        setQuery('')
        openThread(res.conversation._id)
        notify('Group created')
      }
    } catch (err) {
      notify(err.response?.data?.message || 'Could not create group')
    }
  }

  const tabItems = view === 'chat' ? ['All', 'Unread', 'Groups'] : section.tabs ?? []

  if (booting) {
    return (
      <div className={`app-theme ${light ? 'theme-light' : ''}`}>
        <div className="auth-page">
          <div className="auth-brand"><span className="brand"><Shrimp /></span><span>Shrimple<span className="muted">Loading…</span></span></div>
        </div>
      </div>
    )
  }

  if (!user || needsProfile) {
    return (
      <div className={light ? 'theme-light app-theme' : 'app-theme'}>
        <Auth initialStep={needsProfile ? 'profile' : 'signin'} onAuthenticated={handleAuthenticated} />
      </div>
    )
  }

  return (
    <div className={`app-theme ${light ? 'theme-light' : ''}`}>
      <div className={`app-shell ${mobileOpen && view === 'chat' ? 'mobile-thread' : ''}`}>
        <nav className="rail" aria-label="Primary navigation">
          <button className="brand" aria-label="Shrimple home" title="Shrimple" onClick={() => navigate('chat')}><Shrimp /></button>
          <div className="rail-rule" />
          <div className="rail-links">
            {sections.slice(0, 6).map((item) => (
              <button
                key={item.id}
                className={`rail-link ${view === item.id ? 'current' : ''}`}
                aria-label={item.label}
                title={item.label}
                aria-current={view === item.id ? 'page' : undefined}
                onClick={() => navigate(item.id)}
              >
                <Icon name={item.icon} size={22} />
                {item.id === 'chat' && unreadThreads > 0 && (
                  <span className="nav-number" aria-label={`${unreadThreads} unread conversations`}>{unreadThreads}</span>
                )}
                {item.id === 'bell' && unreadNotifs > 0 && <span className="nav-ping" />}
              </button>
            ))}
          </div>
          <div className="rail-bottom">
            <button
              className={`rail-link ${view === 'settings' ? 'current' : ''}`}
              aria-label="Settings"
              title="Settings"
              aria-current={view === 'settings' ? 'page' : undefined}
              onClick={() => navigate('settings')}
            >
              <Icon name="settings" size={22} />
            </button>
            <div className="rail-rule" />
            <button
              className="account-button"
              aria-label="Account controls"
              title={me.name}
              aria-expanded={popup === 'account'}
              onClick={() => togglePopup('account')}
            >
              <Avatar person={me} size={36} status />
            </button>
            {popup === 'account' && (
              <div className="popover account-popup">
                <div className="menu-label">{me.name}</div>
                <button onClick={() => navigate('profile')}>View profile</button>
                <button onClick={() => { setLight(!light); setPopup('') }}>{light ? 'Use dark theme' : 'Use light theme'}</button>
                <button onClick={handleSignOut}>Sign out</button>
              </div>
            )}
          </div>
        </nav>

        <aside className={`sidebar ${view !== 'chat' ? 'sidebar-other' : ''}`} aria-label={`${section.label} sidebar`}>
          <div className="sidebar-top">
            <div className="eyebrow"><span className="tiny-star"><Icon name="spark" size={13} /></span> SHRIMPLE</div>
            <div className="flex items-center justify-between gap-3">
              <h1>{section.label}</h1>
              {view === 'chat' && (
                <IconButton icon="compose" label="New message" className="compose-new" onClick={() => setOverlay('compose')} />
              )}
            </div>
            <p className="muted sidebar-description">{view === 'chat' ? 'Your conversations, all in one place.' : section.description}</p>
            {['chat', 'feed', 'people', 'bookmark'].includes(view) && (
              <label className="search-field">
                <Icon name="search" size={18} />
                <input
                  ref={search}
                  aria-label={`Search ${section.label.toLowerCase()}`}
                  placeholder={view === 'chat' ? 'Search conversations' : `Search ${section.label.toLowerCase()}`}
                  value={query}
                  onChange={(event) => setQuery(event.target.value)}
                />
                {query ? (
                  <IconButton icon="close" label="Clear search" size={15} onClick={() => { setQuery(''); search.current?.focus() }} />
                ) : (
                  <kbd>⌘ K</kbd>
                )}
              </label>
            )}
            <div className={`filters ${view !== 'chat' ? 'other-filters' : ''}`} role="group" aria-label={`${section.label} filters`}>
              {tabItems.map((item) => (
                <button key={item} aria-pressed={tab === item} onClick={() => setTab(item)}>
                  {item}
                  {item === 'Unread' && unreadThreads > 0 && <span>{unreadThreads}</span>}
                  {item === 'Requests' && requests.length > 0 && <span>{requests.length}</span>}
                </button>
              ))}
            </div>
          </div>

          {view === 'chat' && (
            <>
              <div className="list-heading">
                <span>{tab === 'Groups' ? 'GROUP CONVERSATIONS' : tab === 'Unread' ? 'UNREAD MESSAGES' : 'RECENT CONVERSATIONS'}</span>
                <IconButton icon="plus" size={17} label="Create group" onClick={() => { setFormName(''); setGroupChoices([]); setOverlay('group') }} />
              </div>
              <div className="chat-list">
                {chatRows.length ? (
                  chatRows.map((item) => (
                    <button
                      type="button"
                      key={item.id}
                      className={`chat-item ${current?.id === item.id ? 'selected' : ''}`}
                      aria-current={current?.id === item.id ? 'true' : undefined}
                      onClick={() => openThread(item.id)}
                    >
                      <Avatar person={item} status />
                      <span className="chat-item-copy">
                        <strong>{item.name}</strong>
                        <span className="chat-preview">{privacy ? 'Preview hidden' : item.preview || (item.group ? 'New group' : 'Say hi!')}</span>
                      </span>
                      <span className="chat-item-meta">
                        <span>{item.time}</span>
                        {!!item.unread && <b className="unread-badge">{item.unread}</b>}
                      </span>
                    </button>
                  ))
                ) : (
                  <p className="muted px-3 py-6">{query ? 'No matching conversations.' : 'No conversations yet.'}</p>
                )}
              </div>
              <div className="sidebar-footer"><span className="footer-dot" /> <span>Connected · {me.name}</span></div>
            </>
          )}
        </aside>

        <main className={`main-panel ${view === 'chat' ? 'conversation' : 'secondary-panel'}`}>
          {view === 'chat' ? (
            current ? (
              <>
                <header className="chat-header">
                  <IconButton icon="back" label="Back to conversations" className="mobile-back" onClick={() => setMobileOpen(false)} />
                  <button className="contact-heading" onClick={() => setOverlay('details')}>
                    <Avatar person={current} size={46} status />
                    <span className="min-w-0">
                      <strong>{current.name}</strong>
                      <span className={`contact-status ${current.online ? 'online' : ''}`}>
                        {current.group ? `${current.participants.length} members` : current.online ? <><i />Online</> : 'Offline'}
                      </span>
                    </span>
                  </button>
                  <div className="header-actions">
                    <IconButton icon="phone" label="Voice call" onClick={() => showCall('voice')} />
                    <IconButton icon="video" label="Video call" onClick={() => showCall('video')} />
                    <span className="action-divider" />
                    <IconButton icon="info" label="Conversation information" className="header-info" onClick={() => setOverlay('details')} />
                    <IconButton icon="more" label="Conversation menu" expanded={popup === 'conversation'} onClick={() => togglePopup('conversation')} />
                    {popup === 'conversation' && (
                      <div className="popover header-popover">
                        <button onClick={() => { setOverlay('details'); setPopup('') }}>Conversation details</button>
                        <button
                          onClick={() => {
                            const isMuted = muted.includes(current.id)
                            setMuted((prev) => (isMuted ? prev.filter((id) => id !== current.id) : [...prev, current.id]))
                            setPopup('')
                            notify(isMuted ? 'Conversation unmuted' : 'Conversation muted')
                          }}
                        >
                          {muted.includes(current.id) ? 'Unmute conversation' : 'Mute conversation'}
                        </button>
                      </div>
                    )}
                  </div>
                </header>

                <div className="timeline" ref={timeline}>
                  <div className="timeline-inner">
                    <div className="date-divider"><span>Today, {dayLabel()}</span></div>
                    {privacy && !reveal ? (
                      <div className="empty">
                        <div className="empty-icon"><Icon name="lock" /></div>
                        <h2>Conversation hidden</h2>
                        <p className="muted">Anti-peep mode is on.</p>
                        <button className="primary" onClick={() => setReveal(true)}>Reveal messages</button>
                      </div>
                    ) : messages.length ? (
                      messages.map((message, index) => {
                        const senderId = message.senderId?._id || message.senderId
                        const mine = senderId === myId
                        const senderObj = current.participants.find((p) => p._id === senderId)
                        const sender = senderObj ? { ...senderObj, name: senderObj.displayName } : current
                        const previous = messages[index - 1]
                        const prevSenderId = previous?.senderId?._id || previous?.senderId
                        const grouped = !!previous && prevSenderId === senderId
                        const msgReactions = Array.isArray(message.reactions) ? message.reactions : []
                        const myReaction = msgReactions.find((r) => (r.userId?._id || r.userId) === myId)

                        return (
                          <div key={message._id} className={`message-row ${mine ? 'sent' : 'received'} ${grouped ? 'grouped' : ''}`}>
                            {!mine && <div className="message-avatar">{!grouped && <Avatar person={sender} size={34} />}</div>}
                            <div className="message-content">
                              {!mine && !grouped && (
                                <div className="message-meta">
                                  <strong>{sender.name.split(' ')[0]}</strong>
                                  <span>{formatTime(message.createdAt)}</span>
                                </div>
                              )}
                              <div className="message-body">
                                {message.content && <div className="bubble">{message.content}</div>}
                                {message.imgUrl && (
                                  <button type="button" className="attachment" onClick={() => openImage('Image', message.imgUrl)}>
                                    <img src={message.imgUrl} alt="Attachment" />
                                  </button>
                                )}
                                {message.fileUrl && (
                                  message.messageType === 'audio' ? (
                                    <audio controls src={message.fileUrl} />
                                  ) : message.messageType === 'video' ? (
                                    <video controls src={message.fileUrl} />
                                  ) : (
                                    <a className="file-link" href={message.fileUrl} target="_blank" rel="noreferrer">
                                      <Icon name="clip" />Attachment
                                    </a>
                                  )
                                )}
                                <IconButton
                                  icon="more"
                                  size={17}
                                  label="Message actions"
                                  className="touch-message-menu"
                                  expanded={popup === `actions-${message._id}`}
                                  onClick={() => togglePopup(`actions-${message._id}`)}
                                />
                                <div className={`message-actions ${popup === `react-${message._id}` || popup === `actions-${message._id}` ? 'shown' : ''}`}>
                                  <IconButton
                                    icon="smile"
                                    size={16}
                                    label="React to message"
                                    expanded={popup === `react-${message._id}`}
                                    onClick={() => togglePopup(`react-${message._id}`)}
                                  />
                                  <IconButton
                                    icon="reply"
                                    size={16}
                                    label="Reply to message"
                                    onClick={() => {
                                      setReply(message)
                                      setPopup('')
                                      composer.current?.focus()
                                    }}
                                  />
                                  {popup === `react-${message._id}` && (
                                    <div className="popover emoji-popover">
                                      {emojis.map((emoji) => (
                                        <button key={emoji} aria-label={`React ${emoji}`} onClick={() => react(message._id, emoji)}>{emoji}</button>
                                      ))}
                                    </div>
                                  )}
                                </div>
                              </div>
                              {msgReactions.length > 0 && (
                                <button
                                  className="reaction"
                                  aria-pressed={!!myReaction}
                                  onClick={() => react(message._id, msgReactions[0].emoji)}
                                >
                                  {msgReactions[0].emoji} <span>{msgReactions.length}</span>
                                </button>
                              )}
                              {mine && (
                                <div className="delivery">
                                  <span>{formatTime(message.createdAt)}</span>
                                  <span className="read-check" title="Sent"><Icon name="checks" size={16} /></span>
                                </div>
                              )}
                            </div>
                          </div>
                        )
                      })
                    ) : (
                      <Empty icon="chat" title="Start the conversation">Send the first message to {current.name}.</Empty>
                    )}
                  </div>
                </div>

                <div className="composer-wrap">
                  <form className="composer" onSubmit={send}>
                    {reply && (
                      <div className="composer-reply">
                        <Icon name="reply" size={18} />
                        <span>Replying to: {reply.content || 'Attachment'}</span>
                        <IconButton icon="close" label="Cancel reply" onClick={() => setReply(null)} />
                      </div>
                    )}
                    <div className="composer-row">
                      <IconButton icon="plus" label="Add attachment" className="attach-button" onClick={() => fileInput.current?.click()} />
                      <input
                        type="file"
                        ref={fileInput}
                        hidden
                        onChange={(event) => {
                          const file = event.target.files?.[0]
                          if (file) send(undefined, file)
                          event.target.value = ''
                        }}
                      />
                      <textarea
                        ref={composer}
                        rows={1}
                        aria-label="Message"
                        placeholder="Write a message…"
                        value={draft}
                        onChange={(event) => setDrafts((prev) => ({ ...prev, [current.id]: event.target.value }))}
                        onKeyDown={(event) => {
                          if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
                            event.preventDefault()
                            send()
                          }
                        }}
                      />
                      <div className="composer-tools">
                        <IconButton icon="smile" label="Choose emoji" expanded={popup === 'emoji'} onClick={() => togglePopup('emoji')} />
                        <button className="send-button" type="submit" aria-label="Send message" disabled={!draft.trim()}><Icon name="send" size={19} /></button>
                        {popup === 'emoji' && (
                          <div className="popover emoji-popover composer-emojis">
                            {emojis.map((emoji) => (
                              <button
                                key={emoji}
                                aria-label={`Insert ${emoji}`}
                                onClick={() => {
                                  setDrafts((prev) => ({ ...prev, [current.id]: draft + emoji }))
                                  setPopup('')
                                  composer.current?.focus()
                                }}
                                type="button"
                              >
                                {emoji}
                              </button>
                            ))}
                          </div>
                        )}
                      </div>
                    </div>
                  </form>
                  <div className="composer-hint">
                    <span><kbd>Enter</kbd> to send <span className="hint-dot">·</span> <kbd>Shift + Enter</kbd> for a new line</span>
                    {privacy && reveal && <button className="link-button" onClick={() => setReveal(false)}>Hide messages</button>}
                  </div>
                </div>
              </>
            ) : (
              <div className="timeline">
                <Empty icon="chat" title="No conversation selected">
                  Add a friend or start a new conversation from the sidebar.
                </Empty>
              </div>
            )
          ) : (
            <>
              <header className="view-header">
                <div className="view-icon"><Icon name={section.icon} /></div>
                <div>
                  <h2>{view === 'profile' ? person?.name || me.name : tab || section.label}</h2>
                  <p className="muted">{section.description}</p>
                </div>
              </header>
              <div className="view-content">
                {view === 'settings' && (
                  <Settings
                    tab={tab}
                    light={light}
                    setLight={setLight}
                    privacy={privacy}
                    setPrivacy={setPrivacy}
                    language={language}
                    setLanguage={setLanguage}
                    onEdit={showEdit}
                    onSignOut={handleSignOut}
                  />
                )}
                {['feed', 'bookmark', 'play'].includes(view) && (
                  <Feed
                    view={view}
                    tab={tab}
                    query={query}
                    posts={posts}
                    savedIds={savedIds}
                    currentUserId={myId}
                    onCreatePost={handleCreatePost}
                    onLikePost={handleLikePost}
                    onCommentPost={handleCommentPost}
                    onToggleSave={toggleSave}
                    onImage={openImage}
                    onShare={(post) => {
                      setSharePost(post)
                      setOverlay('share')
                    }}
                    onProfile={showProfile}
                  />
                )}
                {view === 'people' && (
                  <Friends
                    tab={tab}
                    query={query}
                    message={openThreadWithFriend}
                    profile={showProfile}
                    requests={requests}
                    respond={changeRequest}
                    friends={friends}
                    onSendRequest={handleSendFriendRequest}
                  />
                )}
                {view === 'profile' && (
                  <Profile
                    person={person || me}
                    own={!person || person._id === myId}
                    onEdit={showEdit}
                    onMessage={() => {
                      if (person?._id) openThreadWithFriend(person._id)
                    }}
                  />
                )}
                {view === 'bell' && (
                  notificationsList.length ? (
                    <div className="content-stack">
                      <div className="surface settings-card">
                        <div className="flex flex-wrap items-center justify-between gap-3">
                          <h2>Recent activity</h2>
                          {unreadNotifs > 0 && (
                            <button
                              className="secondary"
                              onClick={async () => {
                                await api.put('/api/notifications/read-all').catch(() => {})
                                setNotificationsList((prev) => prev.map((n) => ({ ...n, isRead: true })))
                              }}
                            >
                              Mark all as read
                            </button>
                          )}
                        </div>
                        {notificationsList.map((n) => (
                          <div className="activity-row" key={n._id}>
                            <Avatar person={{ name: n.sender?.displayName || 'Shrimple', avatarURL: n.sender?.avatarURL }} />
                            <span>
                              <strong>{n.sender?.displayName || 'Activity'}</strong> {n.message || n.type}
                              <span className="muted block">{formatTime(n.createdAt)}</span>
                            </span>
                          </div>
                        ))}
                      </div>
                    </div>
                  ) : (
                    <Empty icon="bell" title="You’re all caught up">New activity will appear here.</Empty>
                  )
                )}
              </div>
            </>
          )}
        </main>
      </div>

      {overlay === 'compose' && (
        <Modal title="New message" onClose={() => setOverlay(null)}>
          <p className="muted">Choose a friend to message.</p>
          <div className="grid gap-1">
            {friends.length ? (
              friends.map((friend) => (
                <button className="activity-row" key={friend.id} onClick={() => openThreadWithFriend(friend.id)}>
                  <Avatar person={friend} size={36} />
                  {friend.name}
                  <span className="ml-auto"><Icon name="arrow" size={17} /></span>
                </button>
              ))
            ) : (
              <p className="muted">No friends yet. Add friends in the Friends tab.</p>
            )}
          </div>
          <button className="secondary" onClick={() => { setFormName(''); setGroupChoices([]); setOverlay('group') }}>
            <Icon name="people" />Create a group
          </button>
        </Modal>
      )}

      {overlay === 'group' && (
        <Modal title="Create group" onClose={() => setOverlay(null)}>
          <form className="grid gap-4" onSubmit={groupSubmit}>
            <label className="grid gap-2">
              Group name
              <input
                className="field"
                placeholder="Enter a group name"
                maxLength={40}
                required
                value={formName}
                onChange={(event) => setFormName(event.target.value)}
              />
            </label>
            <fieldset>
              <legend className="muted pb-2">Add friends</legend>
              {friends.map((friend) => (
                <label className="activity-row cursor-pointer" key={friend.id}>
                  <Avatar person={friend} size={30} />
                  {friend.name}
                  <input
                    className="ml-auto accent-violet-500"
                    type="checkbox"
                    checked={groupChoices.includes(friend.id)}
                    onChange={() =>
                      setGroupChoices((prev) => (prev.includes(friend.id) ? prev.filter((id) => id !== friend.id) : [...prev, friend.id]))
                    }
                  />
                </label>
              ))}
            </fieldset>
            <button className="primary" disabled={!formName.trim() || !groupChoices.length}>Create group</button>
          </form>
        </Modal>
      )}

      {overlay === 'details' && current && (
        <Modal title="Conversation information" onClose={() => setOverlay(null)}>
          <div className="flex items-center gap-3">
            <Avatar person={current} size={54} status />
            <div>
              <h3>{current.name}</h3>
              <p className="muted">{current.group ? `${current.participants.length} members` : current.online ? 'Online' : 'Offline'}</p>
            </div>
          </div>
          {current.group ? (
            <>
              <h3>Members</h3>
              <ul className="muted grid gap-2">
                <li>{me.name} (you)</li>
                {currentMembers.map((m) => <li key={m._id}>{m.displayName}</li>)}
              </ul>
              {friends.some((f) => !currentMembers.some((m) => m._id === f.id)) && (
                <label className="grid gap-2">
                  Add a member
                  <select
                    className="field"
                    value=""
                    onChange={async (event) => {
                      const memberId = event.target.value
                      if (!memberId) return
                      try {
                        await chatService.addMembers(current.id, [memberId])
                        const refreshed = await chatService.fetchConversations()
                        setRawConversations(refreshed?.conversations || [])
                        notify('Member added')
                      } catch {
                        notify('Could not add member')
                      }
                    }}
                  >
                    <option value="">Choose a friend</option>
                    {friends
                      .filter((f) => !currentMembers.some((m) => m._id === f.id))
                      .map((f) => <option key={f.id} value={f.id}>{f.name}</option>)}
                  </select>
                </label>
              )}
            </>
          ) : (
            <button
              className="secondary"
              onClick={() => {
                const other = currentMembers[0]
                showProfile(other ? { ...other, name: other.displayName, online: current.online } : current)
              }}
            >
              View profile
            </button>
          )}
        </Modal>
      )}

      {overlay === 'image' && (
        <Modal title={media?.name ?? 'Photo'} wide onClose={() => setOverlay(null)}>
          {media?.url && <img className="media-full" src={media.url} alt={media.name} />}
        </Modal>
      )}

      {(overlay === 'voice' || overlay === 'video') && current && (
        <Modal title={`${current.group ? 'Group ' : ''}${overlay === 'video' ? 'video' : 'voice'} call`} onClose={() => setOverlay(null)}>
          <div className="call-stage">
            <Avatar person={current} size={82} />
            <h2>{current.name}</h2>
            <p className="muted">Call preview</p>
          </div>
          <div className="flex justify-center gap-3">
            <IconButton icon="mic" label="Microphone" active={mic} onClick={() => setMic(!mic)} />
            {overlay === 'video' && <IconButton icon="video" label="Camera" active={camera} onClick={() => setCamera(!camera)} />}
            <IconButton icon="phone" label="End call" className="hang-up" onClick={() => setOverlay(null)} />
          </div>
        </Modal>
      )}

      {overlay === 'edit' && (
        <Modal title="Edit profile" onClose={() => setOverlay(null)}>
          <form
            className="grid gap-4"
            onSubmit={async (event) => {
              event.preventDefault()
              if (!formName.trim()) return
              try {
                const res = await authService.updateProfile({ displayName: formName.trim() })
                const updatedUser = res?.user || { ...user, displayName: formName.trim() }
                setUser(updatedUser)
                if (person?._id === myId) setPerson({ ...me, name: formName.trim() })
                setOverlay(null)
                notify('Profile updated')
              } catch (err) {
                notify(err.response?.data?.message || 'Could not update profile')
              }
            }}
          >
            <label className="grid gap-2">
              Display name
              <input className="field" required maxLength={40} value={formName} onChange={(event) => setFormName(event.target.value)} />
            </label>
            <button className="primary">Save profile</button>
          </form>
        </Modal>
      )}

      {overlay === 'share' && sharePost && (
        <Modal title="Share post" onClose={() => setOverlay(null)}>
          <p className="muted">Send this post to a conversation.</p>
          {threadList.slice(0, 6).map((thread) => (
            <button
              key={thread.id}
              className="activity-row"
              onClick={async () => {
                const text = `Shared a post from ${sharePost.author?.displayName || 'User'}: ${sharePost.content || ''}`.trim()
                try {
                  if (thread.group) {
                    await chatService.sendGroupMessage(thread.id, text)
                  } else {
                    await chatService.sendDirectMessage(thread.otherUserId, text, thread.id)
                  }
                  setOverlay(null)
                  notify(`Post shared with ${thread.name}`)
                } catch {
                  notify('Could not share post')
                }
              }}
            >
              <Avatar person={thread} size={34} />
              {thread.name}
            </button>
          ))}
        </Modal>
      )}

      {toast && <div className="toast" role="status"><Icon name="check" size={18} />{toast}</div>}
    </div>
  )
}
