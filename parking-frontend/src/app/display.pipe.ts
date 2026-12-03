import { Pipe, PipeTransform } from '@angular/core';

@Pipe({name:'chargingDays'})
export class ChargingDaysPipe implements PipeTransform {
  private readonly days: Record<string, string> = {
    MON:'ponedeljak', TUE:'utorak', WED:'sreda', THU:'četvrtak',
    FRI:'petak', SAT:'subota', SUN:'nedelja'
  };
  transform(value: string): string {
    const formatted = value.split(',').map(part => {
      const tokens = part.trim().split('-');
      if (tokens.length > 2 || tokens.some(token => !this.days[token.trim()])) return part.trim();
      return tokens.map(token => this.days[token.trim()]).join('–');
    }).join(', ');
    return formatted ? formatted[0].toLocaleUpperCase('sr-Latn-RS') + formatted.slice(1) : formatted;
  }
}

@Pipe({name:'shortTime'})
export class ShortTimePipe implements PipeTransform {
  transform(value: string): string {
    return /^(\d{2}:\d{2})(?::\d{2}(?:\.\d+)?)?$/.exec(value)?.[1] ?? value;
  }
}

@Pipe({name:'durationRange'})
export class DurationRangePipe implements PipeTransform {
  transform(minimum: number, maximum: number): string {
    return minimum === maximum ? `${minimum} min` : `${minimum}–${maximum} min`;
  }
}

@Pipe({name:'serbianAmount'})
export class SerbianAmountPipe implements PipeTransform {
  private readonly formatter = new Intl.NumberFormat('sr-Latn-RS', {minimumFractionDigits:2, maximumFractionDigits:2});
  transform(value: number): string { return this.formatter.format(value); }
}

@Pipe({name:'paymentMethodName'})
export class PaymentMethodNamePipe implements PipeTransform {
  transform(value: string): string {
    return ({CARD:'Platna kartica', QR:'QR kod', PAYPAL:'PayPal', CRYPTO:'Kriptovaluta'} as Record<string,string>)[value] ?? value;
  }
}
