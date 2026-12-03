import { ChargingDaysPipe, DurationRangePipe, PaymentMethodNamePipe, SerbianAmountPipe, ShortTimePipe } from './display.pipe';

describe('Serbian display formatting', () => {
  it('translates day ranges and preserves unknown codes', () => {
    const pipe = new ChargingDaysPipe();
    expect(pipe.transform('MON-SAT')).toBe('Ponedeljak–subota');
    expect(pipe.transform('MON-FRI,SUN')).toBe('Ponedeljak–petak, nedelja');
    expect(pipe.transform('CUSTOM')).toBe('CUSTOM');
  });
  it('omits seconds from local times', () => {
    const pipe = new ShortTimePipe();
    expect(pipe.transform('07:00:00')).toBe('07:00');
    expect(pipe.transform('21:00')).toBe('21:00');
    expect(pipe.transform('unknown')).toBe('unknown');
  });
  it('shows a single duration when minimum and maximum match', () => {
    const pipe = new DurationRangePipe();
    expect(pipe.transform(60,60)).toBe('60 min');
    expect(pipe.transform(60,120)).toBe('60–120 min');
  });
  it('formats monetary amounts in Serbian notation', () => {
    const pipe = new SerbianAmountPipe();
    expect(pipe.transform(120)).toBe('120,00');
    expect(pipe.transform(1234.5)).toBe('1.234,50');
  });
  it('translates known payment methods while preserving unknown ones', () => {
    const pipe = new PaymentMethodNamePipe();
    expect(pipe.transform('CARD')).toBe('Platna kartica');
    expect(pipe.transform('OTHER')).toBe('OTHER');
  });
});
