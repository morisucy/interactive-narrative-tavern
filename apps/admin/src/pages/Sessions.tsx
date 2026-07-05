import { useEffect, useState } from 'react'
import { getSessions, deleteSession } from '../services/api'

interface Session {
  id: string
  userId: string
  status: string
  createdAt?: string
}

export default function Sessions() {
  const [data, setData] = useState<Session[]>([])
  const [error, setError] = useState('')

  const load = () => {
    getSessions()
      .then(d => setData(d as Session[]))
      .catch(() => setError('加载失败'))
  }

  useEffect(() => { load() }, [])

  const handleDelete = async (id: string) => {
    if (!confirm('确认删除该会话？')) return
    try {
      await deleteSession(id)
      load()
    } catch {
      setError('删除失败')
    }
  }

  if (error) return <p className="text-red-500">{error}</p>

  return (
    <div>
      <h1 className="text-2xl font-bold mb-6">Sessions</h1>
      <div className="bg-white rounded-lg shadow overflow-x-auto">
        <table className="w-full text-sm">
          <thead className="bg-gray-50 text-gray-600">
            <tr>
              <th className="px-4 py-3 text-left">ID</th>
              <th className="px-4 py-3 text-left">用户 ID</th>
              <th className="px-4 py-3 text-left">状态</th>
              <th className="px-4 py-3 text-left">创建时间</th>
              <th className="px-4 py-3 text-left">操作</th>
            </tr>
          </thead>
          <tbody className="divide-y">
            {data.map(row => (
              <tr key={row.id}>
                <td className="px-4 py-3">{row.id}</td>
                <td className="px-4 py-3">{row.userId ?? '-'}</td>
                <td className="px-4 py-3">{row.status ?? '-'}</td>
                <td className="px-4 py-3">{row.createdAt ?? '-'}</td>
                <td className="px-4 py-3">
                  <button onClick={() => handleDelete(row.id)} className="text-red-600">
                    删除
                  </button>
                </td>
              </tr>
            ))}
            {data.length === 0 && (
              <tr><td colSpan={5} className="px-4 py-8 text-center text-gray-400">暂无数据</td></tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  )
}
