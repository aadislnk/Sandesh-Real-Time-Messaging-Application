import { NavLink } from 'react-router-dom'
import Button from './Button'
import { useAuth } from '../auth/AuthProvider'
import { useState } from 'react'

export default function AppShell({ section, conversations, activeId, onSelect, onNew, onSearch, loading, requestCount, children, overlays, connection, onLogout }) {
  const { user } = useAuth()
  const showConversations = section === 'chats'
  const [navigationCollapsed, setNavigationCollapsed] = useState(false)

  return <div className={`app-shell app-section-${section} ${activeId ? 'has-active-chat' : ''} ${navigationCollapsed ? 'navigation-collapsed' : ''}`}>
    <nav className="primary-nav" aria-label="Main navigation">
      <div className="brand-row">
        <NavLink to="/chat" className="brand-link" aria-label="Sandesh chats"><strong className="brand-name">Sandesh</strong></NavLink>
        <button className="nav-collapse-toggle" type="button" aria-label={navigationCollapsed ? 'Expand navigation' : 'Collapse navigation'} aria-expanded={!navigationCollapsed} title={navigationCollapsed ? 'Expand navigation' : 'Collapse navigation'} onClick={() => setNavigationCollapsed((collapsed) => !collapsed)}>{navigationCollapsed ? '»' : '«'}</button>
      </div>
      <div className="primary-nav-links">
        <NavLink to="/chat" end title="Chats" aria-label="Chats" className={({ isActive }) => `primary-nav-link ${isActive ? 'active' : ''}`}><span className="nav-icon">◷</span><span className="nav-label">Chats</span></NavLink>
        <NavLink to="/discover" title="Discover" aria-label="Discover" className={({ isActive }) => `primary-nav-link ${isActive ? 'active' : ''}`}><span className="nav-icon">⌕</span><span className="nav-label">Discover</span></NavLink>
        <NavLink to="/requests" title="Requests" aria-label={`Requests${requestCount > 0 ? `, ${requestCount} incoming` : ''}`} className={({ isActive }) => `primary-nav-link ${isActive ? 'active' : ''}`}><span className="nav-icon">↗</span><span className="nav-label">Requests</span>{requestCount > 0 && <span className="nav-count">{requestCount > 99 ? '99+' : requestCount}</span>}</NavLink>
      </div>
      <div className="profile-card"><span className="avatar avatar-small">{user.displayName.slice(0, 1).toUpperCase()}</span><span><strong>{user.displayName}</strong><small>{user.username ? `@${user.username}` : user.email}</small></span><button className="icon-button" aria-label="Sign out" onClick={onLogout}>↗</button></div>
    </nav>

    {showConversations && <aside className="conversation-panel" aria-label="Conversations">
      <header className="conversation-panel-header"><div><p className="eyebrow">YOUR SPACE</p><h1>Chats</h1></div><Button variant="ghost" aria-label="Start a conversation" onClick={onNew}>＋</Button></header>
      <button className="conversation-search" onClick={onSearch}>⌕ <span>Search chats</span></button>
      <div className="conversation-list">
        {loading ? <div className="list-loading">Loading conversations…</div> : conversations.map((conversation) => {
          const other = conversation.members?.find((member) => member.userId !== user.id)
          const name = conversation.type === 'GROUP' ? conversation.title : (other?.displayName || 'Direct chat')
          const timestamp = formatConversationTime(conversation.latestMessageAt || conversation.createdAt)
          return <button key={conversation.id} className={`conversation-item ${activeId === conversation.id ? 'active' : ''}`} onClick={() => onSelect(conversation.id)}>
            <span className="avatar">{(name || '?').slice(0, 1).toUpperCase()}</span>
            <span className="conversation-copy"><span className="conversation-title"><strong>{name}</strong>{timestamp && <time dateTime={conversation.latestMessageAt || conversation.createdAt}>{timestamp}</time>}</span><small>{conversation.latestMessagePreview || 'No messages yet'}</small></span>
            {conversation.unreadCount > 0 && <span className="unread-count" aria-label={`${conversation.unreadCount} unread messages`}>{conversation.unreadCount > 99 ? '99+' : conversation.unreadCount}</span>}
          </button>
        })}
        {!loading && !conversations.length && <div className="list-empty">No conversations yet.<br />Start a new chat.</div>}
      </div>
      <footer className={`realtime-state ${connection}`}><span />{connection === 'connected' ? 'Live' : connection === 'connecting' || connection === 'reconnecting' ? 'Reconnecting…' : 'Offline mode'}</footer>
    </aside>}

    <main className="main-panel">{children}</main>
    {overlays}
  </div>
}

function formatConversationTime(value) {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  const minutes = Math.floor((Date.now() - date.getTime()) / 60000)
  if (minutes < 1) return 'now'
  if (minutes < 60) return `${minutes}m`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return `${hours}h`
  const days = Math.floor(hours / 24)
  if (days < 7) return `${days}d`
  return date.toLocaleDateString([], { month: 'short', day: 'numeric' })
}
