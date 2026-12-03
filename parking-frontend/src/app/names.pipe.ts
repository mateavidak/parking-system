import { Pipe, PipeTransform } from '@angular/core';
import { Location, Vehicle } from './api.service';
@Pipe({name:'vehicleName'})
export class VehicleNamePipe implements PipeTransform { transform(id:string, values:Vehicle[]):string { return values.find(v=>v.id===id)?.plateNumber ?? '—'; } }
@Pipe({name:'locationName'})
export class LocationNamePipe implements PipeTransform { transform(id:string, values:Location[]):string { return values.find(v=>v.id===id)?.name ?? 'Bez lokacije'; } }
