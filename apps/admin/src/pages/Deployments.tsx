import { useEffect, useState } from 'react'
import { getDeployments } from '../services/api'

export default function Deployments() {
  const [data, setData] = useState<unknown[]>([])
  const [error, setError] = useState('')

  useEffect(() => {
    getDeployments().then(setData).catch(() => setError('加载失败'))
  }, [])

  if (error) return <p className="text-red-500">{error}</p>

  return (
    <div>
      <h1 className="text-2xl font-bold mb-6">Deployments</h1>
      <div className="bg-white rounded-lg shadow overflow-x-auto">
        <table className="w-full text-sm">
          <thead className="bg-gray-50 text-gray-600">
            <tr>
              <th className="px-4 py-3 text-left">ID</th>
              <th className="px-4 py-3 text-left">环境</th>
              <th className="px-4 py-3 text-left">状态</th>
              <th className="px-4 py-3 text-left">创建时间</th>
            </tr>
          </thead>
          <tbody className="divide-y">
            {data.map((row: unknown) => {
              const r = row as Record<string, unknown>
              return (
                <tr key={String(r.id ?? r.environment)}>
                  <td className="px-4 py-3">{String(r.id ?? '-')}</td>
                  <td className="px-4 py-3">{String(r.environment ?? r.env ?? '-')}</td>
                  <td className="px-4 py-3">{String(r.status ?? '-')}</td>
                  <td className="px-4 py-3">{String(r.createdAt ?? r.created_at ?? '-')}</td>
                </tr>
              )
            })}
            {data.length === 0 && (
              <tr><td colSpan={4} className="px-4 py-8 text-center text-gray-400">暂无数据</td></tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  )
}
