import { request } from '../api/httpClient'
export const searchUsers = (token, query, signal) =>
  request(`/api/users?q=${encodeURIComponent(query)}`, { token, signal })

export const listIncomingConnectionRequests = (token) =>
  request('/api/connections/requests/incoming', { token })
export const listOutgoingConnectionRequests = (token) =>
  request('/api/connections/requests/outgoing', { token })
export const sendConnectionRequest = (token, userId) =>
  request('/api/connections/requests', { token, method: 'POST', body: { userId } })
export const acceptConnectionRequest = (token, requestId) =>
  request(`/api/connections/requests/${requestId}/accept`, { token, method: 'POST' })
export const rejectConnectionRequest = (token, requestId) =>
  request(`/api/connections/requests/${requestId}/reject`, { token, method: 'POST' })
export const cancelConnectionRequest = (token, requestId) =>
  request(`/api/connections/requests/${requestId}`, { token, method: 'DELETE' })
