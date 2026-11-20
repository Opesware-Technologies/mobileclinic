/** Mirrors StaffProfilesController.ProfileView. Card views (colleagues) have full=false and every private field null. */
export interface StaffEducation { degree: string; institution: string; year: number | null }
export interface StaffWork { employer: string; role: string; from: string; to: string | null }
export interface StaffProfileView {
  employeeId: string;
  staffId: string;
  fullName: string;
  title: string | null;
  department: string | null;
  staffRoleCode: string | null;
  facilityId: string | null;
  specialty: string | null;
  hasPhoto: boolean;
  full: boolean;
  dateOfBirth: string | null;
  licenseNumber: string | null;
  licenseIssuingBody: string | null;
  licenseExpiresOn: string | null;
  about: string | null;
  yearsOfExperience: number | null;
  languages: string[] | null;
  education: StaffEducation[] | null;
  workHistory: StaffWork[] | null;
  version: number | null;
}
export interface StaffSelfUpdate {
  about: string | null;
  education: StaffEducation[];
  workHistory: StaffWork[];
  languages: string[];
  yearsOfExperience: number | null;
}
