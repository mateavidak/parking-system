// Client-side checks of the card form. They only help the customer: the bank validates
// everything again on the server. Card data is never stored or sent anywhere else.
(function () {
  'use strict';

  var form = document.getElementById('card-form');
  if (!form) {
    return;
  }
  var brands = JSON.parse(form.getAttribute('data-brands') || '[]');
  var cvvLength = parseInt(form.getAttribute('data-cvv-length'), 10) || 3;
  var nameMin = parseInt(form.getAttribute('data-name-min'), 10) || 2;
  var nameMax = parseInt(form.getAttribute('data-name-max'), 10) || 150;

  var pan = document.getElementById('pan');
  var name = document.getElementById('cardHolderName');
  var expiry = document.getElementById('expiry');
  var cvv = document.getElementById('securityCode');
  var button = document.getElementById('pay-button');
  var submitted = false;

  function digits(value) {
    return value.replace(/\D/g, '');
  }

  function luhn(number) {
    var sum = 0;
    var double = false;
    for (var i = number.length - 1; i >= 0; i--) {
      var d = number.charCodeAt(i) - 48;
      if (double) {
        d *= 2;
        if (d > 9) {
          d -= 9;
        }
      }
      sum += d;
      double = !double;
    }
    return number.length >= 12 && number.length <= 19 && sum % 10 === 0;
  }

  function prefixMatches(number, prefix) {
    var parts = prefix.split('-');
    if (parts.length === 1) {
      return number.indexOf(prefix) === 0;
    }
    if (number.length < parts[0].length) {
      return false;
    }
    var value = parseInt(number.substring(0, parts[0].length), 10);
    return value >= parseInt(parts[0], 10) && value <= parseInt(parts[1], 10);
  }

  function brandOf(number) {
    for (var i = 0; i < brands.length; i++) {
      var b = brands[i];
      for (var j = 0; j < b.prefixes.length; j++) {
        if (prefixMatches(number, b.prefixes[j])) {
          return b;
        }
      }
    }
    return null;
  }

  function highlightBrand(code) {
    var logos = document.querySelectorAll('.brand');
    for (var i = 0; i < logos.length; i++) {
      logos[i].classList.toggle('active', logos[i].getAttribute('data-brand') === code);
    }
  }

  function panValid() {
    var number = digits(pan.value);
    var brand = brandOf(number);
    return luhn(number) && brand !== null && brand.lengths.indexOf(number.length) >= 0;
  }

  function nameValid() {
    var value = name.value.trim().replace(/\s+/g, ' ');
    return value.length >= nameMin && value.length <= nameMax && /^[\p{L} ]+$/u.test(value);
  }

  function expiryValid() {
    var match = /^(0[1-9]|1[0-2])\/(\d{2})$/.exec(expiry.value.trim());
    if (!match) {
      return false;
    }
    var now = new Date();
    var year = 2000 + parseInt(match[2], 10);
    var month = parseInt(match[1], 10);
    return year > now.getFullYear() || (year === now.getFullYear() && month >= now.getMonth() + 1);
  }

  function cvvValid() {
    return new RegExp('^\\d{' + cvvLength + '}$').test(cvv.value);
  }

  function show(input, errorId, valid) {
    input.classList.toggle('invalid', !valid);
    document.getElementById(errorId).hidden = valid;
    return valid;
  }

  pan.addEventListener('input', function () {
    var number = digits(pan.value).substring(0, 19);
    pan.value = number.replace(/(\d{4})(?=\d)/g, '$1 ');
    var brand = brandOf(number);
    highlightBrand(brand ? brand.code : null);
  });
  expiry.addEventListener('input', function () {
    var value = digits(expiry.value).substring(0, 4);
    expiry.value = value.length > 2 ? value.substring(0, 2) + '/' + value.substring(2) : value;
  });
  cvv.addEventListener('input', function () {
    cvv.value = digits(cvv.value).substring(0, cvvLength);
  });
  pan.addEventListener('blur', function () { show(pan, 'pan-error', panValid()); });
  name.addEventListener('blur', function () { show(name, 'name-error', nameValid()); });
  expiry.addEventListener('blur', function () { show(expiry, 'expiry-error', expiryValid()); });
  cvv.addEventListener('blur', function () { show(cvv, 'cvv-error', cvvValid()); });

  form.addEventListener('submit', function (event) {
    var ok = [
      show(pan, 'pan-error', panValid()),
      show(name, 'name-error', nameValid()),
      show(expiry, 'expiry-error', expiryValid()),
      show(cvv, 'cvv-error', cvvValid())
    ].every(Boolean);
    if (!ok || submitted || button.disabled) {
      event.preventDefault();
      return;
    }
    submitted = true;
    button.disabled = true;
    button.textContent = 'Obrada plaćanja...';
  });

  // Countdown to the expiry of the form; when it runs out the form is disabled.
  var timer = document.getElementById('timer');
  var timerValue = document.getElementById('timer-value');
  var deadline = Date.now() + parseInt(timer.getAttribute('data-seconds-left'), 10) * 1000;

  function tick() {
    var left = Math.max(0, Math.round((deadline - Date.now()) / 1000));
    var minutes = Math.floor(left / 60);
    var seconds = left % 60;
    timerValue.textContent = (minutes < 10 ? '0' : '') + minutes + ':' + (seconds < 10 ? '0' : '') + seconds;
    timer.classList.toggle('warning', left <= 60);
    if (left === 0) {
      var fields = form.querySelectorAll('input, button');
      for (var i = 0; i < fields.length; i++) {
        fields[i].disabled = true;
      }
      timer.hidden = true;
      document.getElementById('expired-message').hidden = false;
      return;
    }
    setTimeout(tick, 1000);
  }
  tick();
})();
