import { useEffect, useState } from 'react'
import { getUsers, updateUserRole } from '../services/api'

interface User {
  id: string
  username: string
  email: string
  role: string
  createdAt?: string
}

export default function Users() {
  const [data, setData] = useState<User[]>([])
  const [error, setError] = useState('')
  const [editingId, setEditingId] = useState<string | null>(null)
  const [newRole, setNewRole] = useState('')

  const load = () => {
    getUsers()
      .then(d => setData(d as User[]))
      .catch(() => setError('加载失败'))
  }

  useEffect(() => { load() }, [])

  const handleSave = async (id: string) => {
    try {
      await updateUserRole(id, newRole)
      setEditingId(null)
      load()
    } catch {
      setError('更新失败')
    }
  }

  if (error) return <p className="text-red-500">{error}</p>

  return (
    <div>
      <h1 className="text-2xl font-bold mb-6">Users</h1>
      <div className="bg-white rounded-lg shadow overflow-x-auto">
        <table className="w-full text-sm">
          <thead className="bg-gray-50 text-gray-600">
            <tr>
              <th className="px-4 py-3 text-left">ID</th>
              <th className="px-4 py-3 text-left">用户名</th>
              <th className="px-4 py-3 text-left">邮箱</th>
              <th className="px-4 py-3 text-left">角色</th>
              <th className="px-4 py-3 text-left">操作</th>
            </tr>
          </thead>
          <tbody className="divide-y">
            {data.map(row => (
              <tr key={row.id}>
                <td className="px-4 py-3">{row.id}</td>
                <td className="px-4 py-3">{row.username ?? '-'}</td>
                <td className="px-4 py-3">{row.email ?? '-'}</td>
                <td className="px-4 py-3">
                  {editingId === row.id ? (
                    <input
                      className="border rounded px-2 py-1 text-sm"
                      value={newRole}
                      onChange={e => setNewRole(e.target.value)}
                    />
                  ) : (
                    row.role ?? '-'
                  )}
                </td>
                <td className="px-4 py-3">
                  {editingId === row.id ? (
                    <>
                      <button onClick={() => handleSave(row.id)} className="text-green-600 mr-2">保存</button>
                      <button onClick={() => setEditingId(null)} className="text-gray-500">取消</button>
                    </>
                  ) : (
                    <button
                      onClick={() => { setEditingId(row.id); setNewRole(row.role ?? '') }}
                      className="text-blue-600"
                    >
                      修改角色
                    </button>
                  )}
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
