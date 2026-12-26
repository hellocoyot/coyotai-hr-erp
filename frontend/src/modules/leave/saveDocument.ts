import { api } from '../../api/client'
import { Refused } from './leaveValues'

/** Adds the certificate to a leave request. */
export async function saveDocument(id: string, file: File) {
  const data = new FormData()
  data.append('file', file)
  const { error, response } = await api.POST('/api/v1/me/leave/requests/{id}/document', { params: { path: { id } }, body: { file: '' }, bodySerializer: () => data })
  if (!response.ok) throw new Refused(error)
}
