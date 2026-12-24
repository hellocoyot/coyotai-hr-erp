import { useTranslation } from 'react-i18next'

/**
 * On their own record everyone except a Company admin acts as an ordinary employee. A person who holds the HR
 * permission to change records, but cannot change this one, is told why and who can.
 */
export function OwnRecordNote({ own, canEdit, holdsEdit }: { own: boolean; canEdit: boolean; holdsEdit: boolean }) {
  const { t } = useTranslation()
  if (!own || canEdit || !holdsEdit) return null
  return (
    <p role="note" className="rounded-lg border bg-muted/40 p-3 text-sm text-muted-foreground">
      {t('employees.ownRecord')}
    </p>
  )
}
