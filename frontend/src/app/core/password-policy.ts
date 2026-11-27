import { AbstractControl, ValidationErrors, ValidatorFn, Validators } from '@angular/forms';

export const PASSWORD_MIN_CHARACTERS = 12;
export const PASSWORD_MAX_CHARACTERS = 72;
export const PASSWORD_MAX_UTF8_BYTES = 72;

export function passwordPolicyValidators(): ValidatorFn[] {
  return [
    Validators.required,
    Validators.minLength(PASSWORD_MIN_CHARACTERS),
    Validators.maxLength(PASSWORD_MAX_CHARACTERS),
    bcryptByteLimit,
  ];
}

function bcryptByteLimit(control: AbstractControl<string>): ValidationErrors | null {
  return new TextEncoder().encode(control.value).length <= PASSWORD_MAX_UTF8_BYTES
    ? null
    : { bcryptByteLimit: true };
}
