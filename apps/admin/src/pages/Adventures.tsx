import { useAdventuresQuery } from '../services/queries'

export default function Adventures() {
  const adventuresQuery = useAdventuresQuery()
  const adventures = adventuresQuery.data?.items ?? []

  return (
    <section>
      <div className="mb-5">
        <h1 className="text-xl font-semibold text-neutral-950">冒险观察</h1>
        <p className="mt-1 text-sm text-neutral-500">只读查看当前 Adventure 运行状态。</p>
      </div>
      {adventuresQuery.isError && <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">冒险列表加载失败</p>}
      {adventuresQuery.isPending && <p className="text-sm text-neutral-500">正在加载...</p>}
      {adventuresQuery.isSuccess && (
        <div className="overflow-x-auto rounded-md border border-neutral-200 bg-white">
          <table className="w-full min-w-[720px] text-left text-sm">
            <thead className="border-b border-neutral-200 bg-neutral-50 text-xs uppercase text-neutral-500">
              <tr>
                <th className="px-4 py-3">Adventure</th>
                <th className="px-4 py-3">账号</th>
                <th className="px-4 py-3">世界</th>
                <th className="px-4 py-3">状态</th>
                <th className="px-4 py-3">回合</th>
                <th className="px-4 py-3">更新时间</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {adventures.map(adventure => (
                <tr key={adventure.id}>
                  <td className="px-4 py-3 font-mono text-xs text-neutral-600">{adventure.id}</td>
                  <td className="px-4 py-3 text-neutral-600">{adventure.accountId}</td>
                  <td className="px-4 py-3 text-neutral-800">{adventure.worldName ?? '-'}</td>
                  <td className="px-4 py-3 text-neutral-700">{adventure.status ?? '-'}</td>
                  <td className="px-4 py-3 text-neutral-700">{adventure.turnCount ?? 0}</td>
                  <td className="px-4 py-3 text-neutral-500">{adventure.updatedAt ?? '-'}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {adventures.length === 0 && <p className="py-10 text-center text-sm text-neutral-400">暂无 Adventure</p>}
        </div>
      )}
    </section>
  )
}
