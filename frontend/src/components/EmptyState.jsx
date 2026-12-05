export default function EmptyState({ title, children }) {
  return <div className="state empty-state"><strong>{title}</strong>{children && <p>{children}</p>}</div>
}
