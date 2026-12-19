import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'

/** The company's lists a job is chosen from. Needs the "organization.view" permission (HR roles have it). */
export function useJobChoices() {
  return useQuery({
    queryKey: ['job-choices'],
    queryFn: async () => {
      const list = async (kind: 'designations' | 'grades' | 'employee_categories' | 'employment_types') => {
        const { data } = await api.GET('/api/v1/organization/lists/{kind}', { params: { path: { kind }, query: { size: 500 } } })
        if (!data) throw new Error('unavailable')
        return data.items
      }
      const [designations, grades, categories, employmentTypes, departments, branches, legalEntities] = await Promise.all([
        list('designations'),
        list('grades'),
        list('employee_categories'),
        list('employment_types'),
        api.GET('/api/v1/organization/departments', { params: { query: { size: 500 } } }).then((r) => {
          if (!r.data) throw new Error('unavailable')
          return r.data.items
        }),
        api.GET('/api/v1/organization/branches', { params: { query: { size: 500 } } }).then((r) => {
          if (!r.data) throw new Error('unavailable')
          return r.data.items
        }),
        api.GET('/api/v1/organization/legal-entities', { params: { query: { size: 500 } } }).then((r) => {
          if (!r.data) throw new Error('unavailable')
          return r.data.items
        }),
      ])
      return { designations, grades, categories, employmentTypes, departments, branches, legalEntities }
    },
    staleTime: 60_000,
  })
}
