import { useCallback, useEffect, useState } from 'react'
import Button from '../components/Button'
import EmptyState from '../components/EmptyState'
import ErrorState from '../components/ErrorState'
import LoadingState from '../components/LoadingState'
import { errorMessage } from '../api/apiError'
import { acceptConnectionRequest, cancelConnectionRequest, listIncomingConnectionRequests, listOutgoingConnectionRequests, rejectConnectionRequest } from '../users/userApi'

export default function RequestsPage({ token, onRequestsChanged }) {
  const [tab, setTab] = useState('incoming')
  const [incoming, setIncoming] = useState([])
  const [outgoing, setOutgoing] = useState([])
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState(null)
  const [error, setError] = useState(null)

  const refresh = useCallback(async () => {
    setLoading(true)
    try {
      const [nextIncoming, nextOutgoing] = await Promise.all([
        listIncomingConnectionRequests(token), listOutgoingConnectionRequests(token)
      ])
      setIncoming(nextIncoming); setOutgoing(nextOutgoing); setError(null)
      await onRequestsChanged()
    } catch (e) { setError(e) }
    finally { setLoading(false) }
  }, [token, onRequestsChanged])

  useEffect(() => { refresh() }, [refresh])

  async function act(request, action) {
    setBusyId(request.id); setError(null)
    try { await action(token, request.id); await refresh() }
    catch (e) { setError(e) }
    finally { setBusyId(null) }
  }

  const requests = tab === 'incoming' ? incoming : outgoing
  return <section className="social-page requests-page">
    <header className="page-heading"><div><p className="eyebrow">CONNECTIONS</p><h1>Requests</h1><p>Choose who you connect with. Accepting a request won’t start a conversation.</p></div></header>
    <div className="request-tabs" role="tablist" aria-label="Connection requests">
      <button role="tab" aria-selected={tab === 'incoming'} className={tab === 'incoming' ? 'selected' : ''} onClick={() => setTab('incoming')}>Incoming <span>{incoming.length}</span></button>
      <button role="tab" aria-selected={tab === 'outgoing'} className={tab === 'outgoing' ? 'selected' : ''} onClick={() => setTab('outgoing')}>Sent <span>{outgoing.length}</span></button>
    </div>
    {error && <div className="page-error"><ErrorState error={error} retry={refresh} /></div>}
    {loading ? <LoadingState label="Loading requests…" /> : !requests.length ? <EmptyState title={tab === 'incoming' ? 'No incoming requests' : 'No sent requests'} /> : <div className="social-list request-list">
      {requests.map((request) => <article className="person-row" key={request.id}>
        <span className="avatar">{request.displayName.slice(0, 1).toUpperCase()}</span>
        <span className="person-copy"><strong>{request.displayName}</strong><small>@{request.username}</small></span>
        {tab === 'incoming' ? <div className="person-actions"><Button disabled={busyId === request.id} onClick={() => act(request, acceptConnectionRequest)}>Accept</Button><Button variant="ghost" disabled={busyId === request.id} onClick={() => act(request, rejectConnectionRequest)}>Reject</Button></div> : <div className="person-actions"><span className="relationship-label">Pending</span><Button variant="ghost" disabled={busyId === request.id} onClick={() => act(request, cancelConnectionRequest)}>Cancel</Button></div>}
      </article>)}
    </div>}
  </section>
}
