## Decisions
- A package rename already covers sub-packages (longest prefix wins), so no new "prefix" syntax is needed. The gap was feedback: the preview now lists the
  concrete packages that change, so a prefix rule can be checked at a glance.
- "Package not found" is a conflict, not a warning: a silent no-op looks like success. Found means a class package equals or starts with the name, or a file
  path contains the folder form.
- The retrace list is computed from the original classes (before any rewrite), so it is correct when packages and classes are renamed together.
- Serializable and JPA checks are warnings: text analysis cannot know whether data exists.
- retrace.txt is a plain text file next to renamed.zip, not inside it, so the renamed project stays free of platform files.
