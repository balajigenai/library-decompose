import { Routes } from '@angular/router';
import { UploadComponent } from './upload.component';
import { JobsComponent } from './jobs.component';
import { CompareComponent } from './compare.component';
import { JobDetailComponent } from './job-detail.component';

export const routes: Routes = [
  { path: '', component: UploadComponent },
  { path: 'jobs', component: JobsComponent },
  { path: 'jobs/:id', component: JobDetailComponent },
  { path: 'compare', component: CompareComponent },
  { path: '**', redirectTo: '' }
];
