import { useEffect, useState } from 'react'
import { getOverview } from '../services/api'

export default function Dashboard() {
  const [data, setData] = useState<Record<string, unknown> | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    getOverview().then(setData).catch(() => setError('加载失败'))
  }, [])

  if (error) return <p className="text-red-500">{error}</p>
  if (!data) return <p className="text-gray-500">加载中...</p>

  const cards = [
    { label: '流水线', value: data.pipelines ?? data.pipelineCount ?? '-' },
    { label: '发布', value: data.releases ?? data.releaseCount ?? '-' },
    { label: '部署', value: data.deployments ?? data.deploymentCount ?? '-' }
  ]

  return (
    <div>
      <h1 className="text-2xl font-bold mb-6">Dashboard</h1>
      <div className="grid grid-cols-3 gap-4">
        {cards.map(c => (
          <div key={c.label} className="bg-white rounded-lg shadow p-6">
            <p className="text-sm text-gray-500">{c.label}</p>
            <p className="text-3xl font-bold mt-1">{String(c.value)}</p>
          </div>
        ))}
      </div>
    </div>
  )
}
