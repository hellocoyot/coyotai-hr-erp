import { Route, Routes } from 'react-router'
import { HomePage } from './modules/system/HomePage'

export default function App() {
  return (
    <Routes>
      <Route path="*" element={<HomePage />} />
    </Routes>
  )
}
