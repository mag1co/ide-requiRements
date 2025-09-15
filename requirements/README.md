# RequiRem Plugin

![RequiRem Logo](src/main/resources/META-INF/pluginIcon.svg)

A high-performance plugin for Python requirements.txt file management in PyCharm and other JetBrains IDEs with Python support, optimized for modern IDEs.

## Performance Optimizations

- **Smart Caching**: Advanced caching mechanisms for package data, file resolution, and PyPI information
- **Reduced Memory Usage**: Optimized memory management for IDE resources
- **Modern API Usage**: Updated to use the latest JetBrains API for better performance and compatibility
- **Faster UI Responsiveness**: Non-blocking operations for long-running tasks

## Attribution

Work on this plugin was inspired by the idea and implementation of the original author, and also due to the suspension of work on the main plugin. The RequiRem plugin has been significantly optimized for performance and updated to support the latest JetBrains IDEs.

Your feedback is important. Continued improvements will be based on your feedback.

## Supported Versions

**Supported IDE Versions**

2024.3 and later

**Supported Products**

- PyCharm Community Edition
- PyCharm Professional Edition
- PyCharm Educational Edition
- IntelliJ IDEA Community Edition
- IntelliJ IDEA Ultimate Edition
- IntelliJ IDEA Educational Edition
- Other JetBrains IDEs with the Python plugin installed

## Syntax

- [PEP 440 -- Version Identification and Dependency Specification](https://www.python.org/dev/peps/pep-0440)
- [PEP 508 -- Dependency Specification for Python Software Packages](https://www.python.org/dev/peps/pep-0508)
- [Requirements File Format](https://pip.pypa.io/en/stable/cli/pip_install/#requirements-file-format)

## Features

- **Syntax Highlighting**: Advanced syntax highlighting for `requirements.txt` files
- **Code Navigation**: Reference to sub-requirements files (Ctrl + click)
- **Package Information**: Open packages in a browser with detailed information (Ctrl + click)
- **Code Formatting**: Intelligent reformatting of requirements files
- **Refactoring Support**: Rename packages across your project
- **Package Management**: Install and uninstall packages directly from the IDE
- **Environment Marker Validation**: Verify that environment markers are valid for your Python environment
- **Smart Caching**: Improved performance through optimized caching of package data
- **Offline Support**: Better handling of network issues with cached package data


## Code Inspections

**PyCharm and other products if the Python plugin is installed:**

- Check if packages are installed
- Check if a package exists
- Check if package version exists
- Check package versions
- Check for duplicate definitions
- Check environment markers


---

Maintained by **break1nbad**.
