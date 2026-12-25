import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Button as PlainButton } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Button, Field } from '../../components/Form'
import { PageHeader } from '../../components/PageHeader'
import { SectionCard } from '../../components/SectionCard'
import { letterError } from './letterValues'
import { Building2 } from 'lucide-react'
import { EmptyState } from '../../components/EmptyState'

type Signing = components['schemas']['LetterSigningView']
type Picture = 'signature' | 'stamp'
/** What is typed and not saved yet, with the saved details it was typed over. */
type Draft = { name: string; title: string; over: Signing }

/** Setup → Letter signing: who signs the letters of each legal company, with the signature and stamp pictures. */
export function LetterSigning() {
  const { t } = useTranslation()
  const signing = useQuery({
    queryKey: ['letter-signing'],
    queryFn: async () => {
      const { data } = await api.GET('/api/v1/letter-signing')
      if (!data) throw new Error('unavailable')
      return data
    },
  })
  return (
    <>
      <PageHeader title={t('setup.tabs.letter-signing')} description={t('setup.about.letter-signing')} />
      {signing.isPending && <Skeleton className="h-40 w-full" />}
      {signing.isError && <p role="alert">{t('error.unknown')}</p>}
      {signing.isSuccess && signing.data.length === 0 && <EmptyState icon={Building2}>{t('letters.noLegalCompany')}</EmptyState>}
      {signing.isSuccess && signing.data.map((x) => <SigningCard key={x.legalEntityId} signing={x} />)}
    </>
  )
}

function SigningCard({ signing }: { signing: Signing }) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  // Kept apart from the saved details: a picture is saved at once, and must not wipe what is being typed.
  const [draft, setDraft] = useState<Draft | null>(null)
  const name = draft?.name ?? signing.signerName ?? ''
  const title = draft?.title ?? signing.signerTitle ?? ''
  const type = (typed: { name?: string; title?: string }) => setDraft({ name, title, over: draft?.over ?? signing, ...typed })
  const [problem, setProblem] = useState('')
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['letter-signing'] })
  const fail = (error: { code: string }) => setProblem(t(`error.${error.code}`, t('error.unknown')))
  const save = useMutation({
    mutationFn: async () => {
      // A picture also raises the version. Only a signer changed by someone else since the typing began is a clash.
      const over = draft?.over ?? signing
      const same = over.signerName === signing.signerName && over.signerTitle === signing.signerTitle
      const { error, response } = await api.PUT('/api/v1/letter-signing/{legalEntityId}', {
        params: { path: { legalEntityId: signing.legalEntityId } },
        body: { version: same ? signing.version : over.version, signerName: name.trim(), signerTitle: title.trim() },
      })
      if (!response.ok) throw letterError(error)
    },
    onSuccess: async () => {
      setProblem('')
      toast.success(t('setup.saved'))
      await refresh()
      setDraft(null)
    },
    onError: fail,
  })
  return (
    <SectionCard icon={Building2} title={signing.legalEntityName} padded={false}>
      <div className="grid lg:grid-cols-2">
        <form
          className="flex flex-col gap-4 p-4 sm:p-5"
          onSubmit={(event) => {
            event.preventDefault()
            save.mutate()
          }}
        >
          <Field label={t('letters.signerName')} value={name} maxLength={120} readOnly={save.isPending} onChange={(event) => type({ name: event.target.value })} />
          <Field label={t('letters.signerTitle')} value={title} maxLength={120} readOnly={save.isPending} onChange={(event) => type({ title: event.target.value })} />
          <div>
            <Button busy={save.isPending}>{t('setup.save')}</Button>
          </div>
          {problem && (
            <p role="alert" className="text-sm text-destructive">
              {problem}
            </p>
          )}
        </form>
        <div className="grid content-start gap-4 border-t bg-muted/60 p-4 sm:grid-cols-2 sm:p-5 lg:border-s lg:border-t-0">
          <PictureBox signing={signing} which="signature" has={signing.hasSignature} onChanged={refresh} onProblem={setProblem} />
          <PictureBox signing={signing} which="stamp" has={signing.hasStamp} onChanged={refresh} onProblem={setProblem} />
        </div>
      </div>
    </SectionCard>
  )
}

function PictureBox(props: { signing: Signing; which: Picture; has: boolean; onChanged: () => void; onProblem: (text: string) => void }) {
  const { t } = useTranslation()
  const input = useRef<HTMLInputElement>(null)
  const path = { legalEntityId: props.signing.legalEntityId, picture: props.which }
  const upload = useMutation({
    mutationFn: async (file: File) => {
      const body = new FormData()
      body.append('file', file)
      const { error, response } = await api.POST('/api/v1/letter-signing/{legalEntityId}/{picture}', {
        params: { path },
        body: { file: '' },
        bodySerializer: () => body,
      })
      if (!response.ok) throw letterError(error)
    },
    onSuccess: () => {
      props.onProblem('')
      props.onChanged()
    },
    onError: (error: { code: string }) => props.onProblem(t(`error.${error.code}`, t('letters.pictureProblem'))),
  })
  const remove = useMutation({
    mutationFn: async () => {
      const { response } = await api.DELETE('/api/v1/letter-signing/{legalEntityId}/{picture}', { params: { path } })
      if (!response.ok) throw new Error('unknown')
    },
    onSuccess: props.onChanged,
  })
  return (
    <div className="flex flex-col gap-2">
      <p className="text-sm font-medium">{t(`letters.${props.which}`)}</p>
      <div className="grid h-28 place-items-center rounded-lg border border-dashed border-input bg-white p-2">
        {props.has ? (
          <img
            alt={t(`letters.${props.which}`)}
            className="max-h-full max-w-full object-contain"
            src={`/api/v1/letter-signing/${props.signing.legalEntityId}/${props.which}?v=${props.signing.version}`}
          />
        ) : (
          <p className="text-center text-sm text-muted-foreground">{t('letters.noPicture')}</p>
        )}
      </div>
      <input
        ref={input}
        type="file"
        accept="image/png,image/jpeg"
        className="sr-only"
        aria-label={t(`letters.${props.which}File`)}
        onChange={(event) => {
          const file = event.target.files?.[0]
          event.target.value = ''
          if (file) upload.mutate(file)
        }}
      />
      <div className="flex flex-wrap gap-2">
        <PlainButton type="button" variant="outline" size="sm" disabled={upload.isPending} onClick={() => input.current?.click()}>
          {t(props.has ? 'letters.replacePicture' : 'letters.addPicture')}
        </PlainButton>
        {props.has && (
          <PlainButton type="button" variant="ghost" size="sm" disabled={remove.isPending} onClick={() => remove.mutate()}>
            {t('letters.removePicture')}
          </PlainButton>
        )}
      </div>
      <p className="text-xs text-muted-foreground">{t('letters.pictureHint')}</p>
    </div>
  )
}
