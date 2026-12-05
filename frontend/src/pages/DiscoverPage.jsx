import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import Button from '../components/Button'
import EmptyState from '../components/EmptyState'
import ErrorState from '../components/ErrorState'
import LoadingState from '../components/LoadingState'
import { errorMessage } from '../api/apiError'
import { searchUsers, sendConnectionRequest } from '../users/userApi'
import { createConversation } from '../conversations/conversationApi'
import { findDirectConversation } from '../conversations/conversationStore'

export default function DiscoverPage({ token, userId, conversations, onOpenConversation, onRequestsChanged }) {
  const [query, setQuery] = useState('')
  const [people, setPeople] = useState([])
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState(null)
  const [error, setError] = useState(null)

  async function loadPeople(signal) {
    setLoading(true)
    try { setPeople(await searchUsers(token, query, signal)); setError(null) }
    catch (e) { if (e.name !== 'AbortError') setError(e) }
    finally { if (!signal?.aborted) setLoading(false) }
  }

  useEffect(() => {
    const controller = new AbortController()
    const timer = setTimeout(() => loadPeople(controller.signal), query ? 220 : 0)
    return () => { clearTimeout(timer); controller.abort() }
  }, [query, token])

  async function connect(person) {
    setBusyId(person.id); setError(null)
    try {
      await sendConnectionRequest(token, person.id)
      await Promise.all([loadPeople(), onRequestsChanged()])
    } catch (e) { setError(e) }
    finally { setBusyId(null) }
  }

  async function message(person) {
    setBusyId(person.id); setError(null)
    try {
      const existing = findDirectConversation(conversations, userId, person.id)
      const conversation = existing || await createConversation(token, { type: 'DIRECT', memberIds: [person.id] })
      onOpenConversation(conversation)
    } catch (e) { setError(e) }
    finally { setBusyId(null) }
  }

  return <section className="social-page discover-page">
    <header className="page-heading"><div><p className="eyebrow">PEOPLE</p><h1>Discover</h1><p>Find people by name or username. Connect before starting a new chat.</p></div></header>
    <label className="social-search"><span>Search people</span><input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Name or @username" autoComplete="off" /></label>
    {error && <div className="page-error"><ErrorState error={error} retry={() => loadPeople()} /></div>}
    {loading ? <LoadingState label="Finding people…" /> : !people.length ? <EmptyState title={query ? 'No people found' : 'No people to discover'}>Try another name or username.</EmptyState> : <div className="social-list" aria-label="People">
      {people.map((person) => <article className="person-row" key={person.id}>
        <span className="avatar">{person.displayName.slice(0, 1).toUpperCase()}</span>
        <span className="person-copy"><strong>{person.displayName}</strong><small>@{person.username}</small></span>
        {person.relationshipStatus === 'CONNECTED' ? <Button variant="ghost" disabled={busyId === person.id} onClick={() => message(person)}>Message</Button> : person.relationshipStatus === 'OUTGOING_PENDING' ? <span className="relationship-label">Requested</span> : person.relationshipStatus === 'INCOMING_PENDING' ? <Link className="text-button" to="/requests">Review request</Link> : <Button variant="ghost" disabled={busyId === person.id} onClick={() => connect(person)}>{busyId === person.id ? 'Sending…' : 'Connect'}</Button>}
      </article>)}
    </div>}
  </section>
}
