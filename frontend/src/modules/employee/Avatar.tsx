import { initials } from './employeeValues'

/** The person's photo, or their initials in a round badge when there is none. */
export function Avatar({ id, name, photoFileId, size = 'md' }: { id: string; name: string; photoFileId?: string; size?: 'md' | 'lg' }) {
  const box = size === 'lg' ? 'size-20 text-2xl' : 'size-10 text-sm'
  if (photoFileId) {
    // The file id in the address makes the browser fetch again after the photo is changed.
    return <img src={`/api/v1/employees/${id}/photo?v=${photoFileId}`} alt="" className={`${box} shrink-0 rounded-full object-cover`} />
  }
  return (
    <span aria-hidden className={`${box} grid shrink-0 place-items-center rounded-full bg-secondary font-semibold text-secondary-foreground`}>
      {initials(name)}
    </span>
  )
}
