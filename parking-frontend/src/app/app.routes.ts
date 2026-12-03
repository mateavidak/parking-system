import { Routes } from '@angular/router';
import { Page } from './page';
import { authGuard } from './api.service';

export const routes: Routes = [
  {path:'prijava',component:Page,data:{page:'prijava'}},
  {path:'registracija',component:Page,data:{page:'registracija'}},
  ...['pocetna','vozila','zone','kupovina','sesije','istorija'].map(page=>({path:page,component:Page,canActivate:[authGuard],data:{page}})),
  ...['success','failed','error'].map(value=>({path:`payment/${value}`,component:Page,canActivate:[authGuard],data:{page:'rezultat'}})),
  {path:'',pathMatch:'full',redirectTo:'pocetna'},
  {path:'**',redirectTo:'pocetna'}
];
