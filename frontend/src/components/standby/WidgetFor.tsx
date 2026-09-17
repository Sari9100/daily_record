import { CalendarWidget } from './CalendarWidget';
import { ClockWidget } from './ClockWidget';
import { ScheduleWidget } from './ScheduleWidget';
import { TelegramSendWidget } from './TelegramSendWidget';
import { TodoWidget } from './TodoWidget';

export type WidgetKind = 'clock' | 'calendar' | 'schedule' | 'todo' | 'telegram';

/** kind 문자열 → 위젯 컴포넌트 스위치. WidgetCarousel의 renderWidget에 그대로 넘긴다. */
export function WidgetFor({ kind }: { kind: string }) {
  switch (kind as WidgetKind) {
    case 'clock':
      return <ClockWidget />;
    case 'calendar':
      return <CalendarWidget />;
    case 'schedule':
      return <ScheduleWidget />;
    case 'todo':
      return <TodoWidget />;
    case 'telegram':
      return <TelegramSendWidget />;
    default:
      return null;
  }
}
