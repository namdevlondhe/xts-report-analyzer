// Filter boxes: hide table rows that do not contain the typed text.
document.querySelectorAll('input[data-filter]').forEach(function (input) {
  var rows = document.querySelectorAll('#' + input.dataset.filter + ' tbody tr');
  input.addEventListener('input', function () {
    var query = input.value.toLowerCase();
    rows.forEach(function (row) {
      row.style.display = row.textContent.toLowerCase().indexOf(query) < 0 ? 'none' : '';
    });
  });
});

// Sortable tables: click a header to sort, click again to reverse. Cells may carry a data-sort key.
document.querySelectorAll('table.sortable').forEach(function (table) {
  table.querySelectorAll('th').forEach(function (th, column) {
    var ascending = false;
    th.addEventListener('click', function () {
      ascending = !ascending;
      var body = table.tBodies[0];
      var rows = Array.prototype.slice.call(body.rows);
      function key(row) {
        var cell = row.cells[column];
        var keyed = cell.querySelector('[data-sort]') || cell;
        var value = keyed.dataset.sort !== undefined ? keyed.dataset.sort : cell.textContent.trim();
        var number = parseFloat(value);
        return isNaN(number) ? value.toLowerCase() : number;
      }
      rows.sort(function (a, b) {
        var x = key(a), y = key(b);
        return (x > y ? 1 : x < y ? -1 : 0) * (ascending ? 1 : -1);
      });
      rows.forEach(function (row) { body.appendChild(row); });
    });
  });
});
