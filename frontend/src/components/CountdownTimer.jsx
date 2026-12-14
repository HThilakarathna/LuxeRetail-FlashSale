import { getCountdownParts } from '../utils/format'

export default function CountdownTimer({ endTime, now, label = 'Flash Sale Ends In' }) {
  const { hours, minutes, seconds } = getCountdownParts(endTime, now)

  return (
    <div className="countdown-card">
      <span className="eyebrow">{label}</span>
      <div className="countdown-digits" aria-label={`Countdown ${hours} hours ${minutes} minutes ${seconds} seconds`}>
        <div className="countdown-unit">
          <strong>{hours}</strong>
          <span>Hours</span>
        </div>
        <div className="countdown-unit">
          <strong>{minutes}</strong>
          <span>Minutes</span>
        </div>
        <div className="countdown-unit">
          <strong>{seconds}</strong>
          <span>Seconds</span>
        </div>
      </div>
      <small style={{ color: 'var(--text-muted)', fontSize: 12 }}>
        Server-validated pricing &amp; live stock reservation
      </small>
    </div>
  )
}
