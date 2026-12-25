import { IconTile } from '../../components/IconTile'
import { requestIcon } from './requestIcons'

export function RequestIcon({ type }: { type: string }) {
  return <IconTile icon={requestIcon(type)} />
}
