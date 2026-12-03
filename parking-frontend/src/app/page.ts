import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ApiService, History, Location, Order, Quote, Session, Vehicle, Zone } from './api.service';
import { finalize } from 'rxjs';
import { LocationNamePipe, VehicleNamePipe } from './names.pipe';
import { ChargingDaysPipe, DurationRangePipe, PaymentMethodNamePipe, SerbianAmountPipe, ShortTimePipe } from './display.pipe';

@Component({selector:'app-page', imports:[CommonModule,ReactiveFormsModule,RouterLink,VehicleNamePipe,LocationNamePipe,ChargingDaysPipe,DurationRangePipe,PaymentMethodNamePipe,SerbianAmountPipe,ShortTimePipe], templateUrl:'./page.html'})
export class Page implements OnInit, OnDestroy {
  private api=inject(ApiService); private fb=inject(FormBuilder); private route=inject(ActivatedRoute); private router=inject(Router); private cd=inject(ChangeDetectorRef);
  page=''; loading=false; error=''; success=''; vehicles:Vehicle[]=[]; zones:Zone[]=[]; locations:Location[]=[];
  sessions:Session[]=[]; history:History[]=[]; quote:Quote|null=null; order:Order|null=null; now=Date.now();
  private ticker?: ReturnType<typeof setInterval>; private poll?: ReturnType<typeof setInterval>; private requestId=crypto.randomUUID();
  loginForm=this.fb.nonNullable.group({email:['',[Validators.required,Validators.email]],password:['',Validators.required]});
  registerForm=this.fb.nonNullable.group({firstName:['',Validators.required],lastName:['',Validators.required],email:['',[Validators.required,Validators.email]],password:['',[Validators.required,Validators.minLength(12)]]});
  vehicleForm=this.fb.nonNullable.group({plateNumber:['',[Validators.required,Validators.maxLength(20)]]});
  purchase=this.fb.nonNullable.group({vehicleId:['',Validators.required],zoneId:['',Validators.required],locationId:[''],durationMinutes:[60,[Validators.required,Validators.min(1)]]});
  ngOnInit() {
    this.page=this.route.snapshot.data['page'];
    if (['vozila','kupovina'].includes(this.page)) this.loadVehicles();
    if (['zone','kupovina'].includes(this.page)) this.loadZones();
    if (['pocetna','sesije'].includes(this.page)) this.loadSessions();
    if (this.page==='istorija') this.api.history().subscribe({next:v=>{this.history=v;this.cd.markForCheck();},error:e=>this.fail(e)});
    if (this.page==='rezultat') { this.refreshOrder(); this.poll=setInterval(()=>this.refreshOrder(),10000); }
    this.ticker=setInterval(()=>{this.now=Date.now();this.cd.markForCheck();},1000);
    this.purchase.valueChanges.subscribe(()=>{ this.quote=null; this.requestId=crypto.randomUUID(); });
  }
  ngOnDestroy() { if(this.ticker) clearInterval(this.ticker); if(this.poll) clearInterval(this.poll); }
  get selectedZone() { return this.zones.find(z=>z.id===this.purchase.controls.zoneId.value); }
  get durations() { const r=this.selectedZone?.rule; if(!r || r.billingUnitMinutes<=0) return []; const values:number[]=[]; for(let n=r.billingUnitMinutes;n<=r.maximumMinutes;n+=r.billingUnitMinutes) if(n>=r.minimumMinutes) values.push(n); return values; }
  get remainingOrder() { return this.order?.status==='CREATED' || this.order?.status==='PAYMENT_PENDING'; }
  login() { if(this.loginForm.invalid||this.loading) return; this.busy(); const v=this.loginForm.getRawValue(); this.api.login(v.email,v.password).pipe(finalize(()=>{this.loading=false;this.cd.markForCheck();})).subscribe({next:()=>void this.router.navigateByUrl('/'),error:e=>this.fail(e)}); }
  register() { if(this.registerForm.invalid||this.loading) return; this.busy(); this.api.register(this.registerForm.getRawValue()).pipe(finalize(()=>{this.loading=false;this.cd.markForCheck();})).subscribe({next:()=>void this.router.navigate(['/prijava'],{queryParams:{registered:'1'}}),error:e=>this.fail(e)}); }
  addVehicle() { if(this.vehicleForm.invalid||this.loading) return; this.busy(); this.api.addVehicle(this.vehicleForm.controls.plateNumber.value).pipe(finalize(()=>{this.loading=false;this.cd.markForCheck();})).subscribe({next:()=>{this.vehicleForm.reset();this.success='Vozilo je sačuvano.';this.loadVehicles();},error:e=>this.fail(e)}); }
  zoneChanged() { this.locations=[]; this.purchase.controls.locationId.setValue(''); const zone=this.selectedZone; if(zone){ this.purchase.controls.durationMinutes.setValue(this.durations[0] ?? zone.rule.minimumMinutes); this.api.locations(zone.id).subscribe({next:v=>{this.locations=v;this.cd.markForCheck();},error:e=>this.fail(e)}); } }
  calculate() { if(this.purchase.invalid||this.loading) return; this.busy(); const p=this.purchase.getRawValue(); this.api.quote({...p,locationId:p.locationId||null,durationMinutes:Number(p.durationMinutes)}).pipe(finalize(()=>{this.loading=false;this.cd.markForCheck();})).subscribe({next:q=>{this.quote=q;this.cd.markForCheck();},error:e=>this.fail(e)}); }
  buy() { if(!this.quote||this.purchase.invalid||this.loading) return; this.busy(); const p=this.purchase.getRawValue(); const data={...p,locationId:p.locationId||null,durationMinutes:Number(p.durationMinutes),requestId:this.requestId,confirmedAmount:this.quote.amount,confirmedCurrency:this.quote.currency};
    this.api.createOrder(data).subscribe({next:o=>this.api.pay(o.id).pipe(finalize(()=>{this.loading=false;this.cd.markForCheck();})).subscribe({next:link=>window.location.assign(link.paymentUrl),error:e=>this.fail(e)}),error:e=>{this.loading=false;this.fail(e);if(e.status===409)this.quote=null;}});
  }
  retryPayment(order:History) { if(this.loading) return; this.busy(); this.api.pay(order.id).pipe(finalize(()=>{this.loading=false;this.cd.markForCheck();})).subscribe({next:link=>window.location.assign(link.paymentUrl),error:e=>this.fail(e)}); }
  countdown(end:string) { const total=Math.max(0,Math.ceil((new Date(end).getTime()-this.now)/1000)); const h=Math.floor(total/3600),m=Math.floor(total%3600/60),s=total%60; return [h,m,s].map(x=>String(x).padStart(2,'0')).join(':'); }
  status(s:string) { return ({CREATED:'Kreiran',PAYMENT_PENDING:'Čeka potvrdu',PAID:'Plaćen',FAILED:'Neuspešno',EXPIRED:'Istekao',REFUNDED:'Refundiran',ACTIVE:'Aktivna'} as Record<string,string>)[s] ?? s; }
  private loadVehicles(){this.api.vehicles().subscribe({next:v=>{this.vehicles=v;this.cd.markForCheck();},error:e=>this.fail(e)});}
  private loadZones(){this.api.zones().subscribe({next:v=>{this.zones=v;this.cd.markForCheck();},error:e=>this.fail(e)});}
  private loadSessions(){this.api.sessions().subscribe({next:v=>{this.sessions=v;this.cd.markForCheck();},error:e=>this.fail(e)});}
  private refreshOrder(){const id=this.route.snapshot.queryParamMap.get('merchantOrderId'); if(!id){this.error='Nedostaje identifikator plaćanja.';this.cd.markForCheck();return;} this.api.orderByMerchant(id).subscribe({next:o=>{this.order=o;if(!this.remainingOrder&&this.poll){clearInterval(this.poll);this.poll=undefined;}this.cd.markForCheck();},error:e=>this.fail(e)});}
  private busy(){this.loading=true;this.error='';this.success='';}
  private fail(e:{error?:{detail?:string};status?:number}){this.error=e.error?.detail || (e.status===0?'Server nije dostupan.':'Zahtev nije uspeo. Pokušajte ponovo.');this.cd.markForCheck();}
}
