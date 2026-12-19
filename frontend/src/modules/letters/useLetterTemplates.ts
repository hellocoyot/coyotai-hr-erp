import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The five letter kinds with their wording, fields and the extra values each asks for. */
export function useLetterTemplates() {
  return useQuery({
    queryKey: ['letter-templates'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/letter-templates')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
}

/** Opens a PDF the server made (a preview) in a new tab. */
export function openPdf(blob: Blob) {
  const url = URL.createObjectURL(blob)
  window.open(url, '_blank', 'noopener')
  setTimeout(() => URL.revokeObjectURL(url), 60_000)
}
